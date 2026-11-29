package ar.edu.uade.da2.mediconecta.ia.negocio;

import jakarta.ejb.Local;

/**
 * Interfaz de negocio del componente de IA (stateless), SCRUM-144 y ADR 0011.
 * Los roles y los atributos de transaccion se declaran sobre la
 * implementacion; aca se documentan.
 */
@Local
public interface ServicioDeIALocal {

    /**
     * Sugiere una especialidad de la lista cerrada a partir de los sintomas que
     * describe el paciente. Siempre devuelve una sugerencia valida: si el
     * modelo no esta disponible o contesta algo invalido, la del respaldo por
     * palabras clave (fuente RESPALDO). Los sintomas no se guardan ni se
     * registran en el log.
     *
     * Roles: PACIENTE. Transaccion: NOT_SUPPORTED (no persiste nada y no
     * retiene una transaccion durante la llamada remota).
     *
     * Falla con DatosInvalidosException si los sintomas, recortados, estan
     * vacios o superan los 1000 caracteres, y con DemasiadosIntentosException
     * (429) si el paciente supero el limite de consultas.
     */
    SugerenciaDeEspecialidad sugerirEspecialidad(String sintomas);
}
