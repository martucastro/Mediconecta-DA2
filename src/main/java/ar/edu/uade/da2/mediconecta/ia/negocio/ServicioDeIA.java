package ar.edu.uade.da2.mediconecta.ia.negocio;

import ar.edu.uade.da2.mediconecta.comun.negocio.DatosInvalidosException;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.DemasiadosIntentosException;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.LimitadorDeIntentos;

import java.time.Duration;
import java.util.Optional;
import java.util.logging.Logger;

import jakarta.annotation.Resource;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.SessionContext;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;

/**
 * Fachada y gateway de IA (SCRUM-144, ADR 0011). Todo lo que separa al
 * paciente del modelo pasa por aca, en este orden:
 *
 * 1. Entrada: los sintomas recortados, de 1 a MAXIMO_SINTOMAS caracteres.
 * 2. Limite por usuario: hasta mediconecta.ia.limite consultas por ventana (LIMITADOR_COMPARTIDO); despues, 429.
 * 3. Llamada al Adapter (ProveedorDeIA), que solo recibe el texto de los
 *    sintomas: ni nombre, ni DNI, ni email, ni id.
 * 4. Guardrail de salida: la respuesta se valida siempre (GuardrailDeSalida).
 * 5. Respaldo: ante cualquier falla del proveedor o una respuesta invalida,
 *    ClasificadorPorPalabrasClave, con fuente RESPALDO. El paciente siempre
 *    recibe una sugerencia de la lista.
 * 6. Signos de alarma: si el texto los tiene, la sugerencia sale urgente
 *    aunque el modelo no lo haya marcado.
 * 7. Privacidad: no se guarda nada y el log lleva solo metadatos (fuente,
 *    especialidad, latencia y clase del error), nunca el texto.
 */
@Stateless
@RolesAllowed("PACIENTE")
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class ServicioDeIA implements ServicioDeIALocal {

    private static final Logger LOGGER = Logger.getLogger(ServicioDeIA.class.getName());

    static final int MAXIMO_SINTOMAS = 1000;

    // Compartido entre las instancias pooled. Maximo y ventana se leen al
    // desplegar: mediconecta.ia.limite (consultas) y mediconecta.ia.ventanaMin.
    private static final LimitadorDeIntentos LIMITADOR_COMPARTIDO = new LimitadorDeIntentos(
            entero("mediconecta.ia.limite", 10),
            Duration.ofMinutes(entero("mediconecta.ia.ventanaMin", 10)));

    private final ProveedorDeIA proveedor;

    private final LimitadorDeIntentos consultas;

    @Resource
    private SessionContext contexto;

    @Inject
    public ServicioDeIA(ProveedorDeIA proveedor) {
        this(proveedor, LIMITADOR_COMPARTIDO, null);
    }

    // Para las pruebas: un limitador y un contexto de llamada propios.
    ServicioDeIA(ProveedorDeIA proveedor, LimitadorDeIntentos consultas, SessionContext contexto) {
        this.proveedor = proveedor;
        this.consultas = consultas;
        this.contexto = contexto;
    }

    @Override
    public SugerenciaDeEspecialidad sugerirEspecialidad(String sintomas) {
        String texto = sintomas == null ? "" : sintomas.strip();
        if (texto.isEmpty()) {
            throw new DatosInvalidosException("Contanos qué síntomas tenés.");
        }
        if (texto.length() > MAXIMO_SINTOMAS) {
            throw new DatosInvalidosException(
                    "La descripción admite hasta " + MAXIMO_SINTOMAS + " caracteres.");
        }

        String usuario = contexto.getCallerPrincipal().getName();
        if (consultas.estaBloqueado(usuario)) {
            throw new DemasiadosIntentosException(
                    "Hiciste demasiadas consultas al asistente. Probá de nuevo en unos minutos.");
        }
        consultas.registrarFallo(usuario);

        long inicio = System.nanoTime();
        String error = null;
        Optional<SugerenciaDeEspecialidad> delModelo;
        try {
            delModelo = GuardrailDeSalida.validar(proveedor.sugerir(texto));
            if (delModelo.isEmpty()) {
                error = "RespuestaInvalida";
            }
        } catch (RuntimeException | LinkageError e) {
            // LinkageError: un conflicto de versiones del SDK en el servidor
            // (ADR 0011) tampoco tiene que dejar al paciente sin respuesta.
            delModelo = Optional.empty();
            error = e.getClass().getSimpleName();
        }

        SugerenciaDeEspecialidad sugerencia = delModelo
                .map(deIA -> ClasificadorPorPalabrasClave.esUrgente(texto) ? deIA.conUrgencia() : deIA)
                .orElseGet(() -> ClasificadorPorPalabrasClave.clasificar(texto));

        long milisegundos = (System.nanoTime() - inicio) / 1_000_000;
        String causa = error;
        LOGGER.info(() -> "IA especialidad: fuente=" + sugerencia.fuente() + " especialidad="
                + sugerencia.especialidad() + " urgente=" + sugerencia.urgente() + " latenciaMs=" + milisegundos
                + (causa == null ? "" : " error=" + causa));
        return sugerencia;
    }

    /** Un entero positivo de una propiedad de sistema, o el valor por defecto. */
    static int entero(String propiedad, int porDefecto) {
        try {
            int valor = Integer.parseInt(System.getProperty(propiedad, String.valueOf(porDefecto)).trim());
            return valor > 0 ? valor : porDefecto;
        } catch (NumberFormatException e) {
            return porDefecto;
        }
    }
}
