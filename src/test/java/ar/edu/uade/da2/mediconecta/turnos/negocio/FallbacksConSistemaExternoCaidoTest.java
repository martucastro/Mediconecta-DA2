package ar.edu.uade.da2.mediconecta.turnos.negocio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AfiliacionDePaciente;
import ar.edu.uade.da2.mediconecta.obrassociales.datos.AutorizacionDAO;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.CoberturaAlConfirmar;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.CoberturaEnLaReserva;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.ObraSocialNoDisponibleException;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.Prestacion;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.ServicioDeObrasSociales;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.ServicioDeObrasSocialesLocal;
import ar.edu.uade.da2.mediconecta.obrassociales.negocio.SistemaDeObraSocial;
import ar.edu.uade.da2.mediconecta.pagos.negocio.CobroAlConfirmar;
import ar.edu.uade.da2.mediconecta.pagos.negocio.CobroInciertoException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.PasarelaNoDisponibleException;
import ar.edu.uade.da2.mediconecta.pagos.negocio.ServicioDePagosLocal;
import ar.edu.uade.da2.mediconecta.pagos.negocio.TurnoReservadoSinCobroException;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.EstadoSesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideo;
import ar.edu.uade.da2.mediconecta.telemedicina.datos.SesionVideoDAO;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ProveedorDeVideoAdapter;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ProveedorDeVideoNoDisponibleException;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.SalaAlConfirmar;
import ar.edu.uade.da2.mediconecta.telemedicina.negocio.ServicioDeTelemedicina;
import ar.edu.uade.da2.mediconecta.turnos.datos.EstadoTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.ModalidadTurno;
import ar.edu.uade.da2.mediconecta.turnos.datos.Turno;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoTestSupport;
import ar.edu.uade.da2.mediconecta.turnos.datos.TurnoDAO;
import ar.edu.uade.da2.mediconecta.usuarios.datos.Usuario;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuarios;
import ar.edu.uade.da2.mediconecta.usuarios.negocio.ServicioDeUsuariosLocal;
import jakarta.ejb.SessionContext;
import jakarta.jms.JMSContext;
import jakarta.jms.JMSProducer;
import jakarta.jms.MapMessage;
import jakarta.jms.Topic;

/**
 * SCRUM-146: con cada sistema externo caido, el flujo afectado sigue
 * funcionando de forma degradada.
 *
 * Arma el flujo real de ServicioDeTurnos con sus observadores y los componentes
 * que cuelgan de ellos (cobertura, pagos, telemedicina), y deja caido solo el
 * borde: el adaptador del sistema externo lanza la misma excepcion que lanza,
 * con timeout o circuito abierto, el cliente HTTP o SOAP real. Lo que se
 * verifica es el comportamiento de cara al paciente: que se reserva, que se
 * confirma, y que no se cobra a ciegas.
 *
 * Lo que no cubre, porque necesita el contenedor (rollback JTA y timers), lo
 * demuestra deploy/smoke-test.sh --resiliencia contra el servidor desplegado.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FallbacksConSistemaExternoCaidoTest {

    private static final Long TURNO_ID = 77L;

    @Mock
    private SessionContext contexto;
    @Mock
    private TurnoDAO turnoDAO;
    @Mock
    private ExpiradorDeHolds expirador;
    @Mock
    private ServicioDeUsuariosLocal servicioDeUsuarios;
    @Mock
    private JMSContext jmsContext;
    @Mock
    private Topic topicoTurnoConfirmado;
    @Mock
    private JMSProducer productor;

    private ServicioDeTurnos servicio;

    private final EventoSincronico<TurnoEnReserva> eventoReserva = new EventoSincronico<>();
    private final EventoSincronico<TurnoEnConfirmacion> eventoConfirmacion = new EventoSincronico<>();
    private final EventoSincronico<TurnoEnCancelacion> eventoCancelacion = new EventoSincronico<>();

    private Usuario paciente;
    private Usuario profesional;

    @BeforeEach
    void preparar() throws Exception {
        paciente = usuario(1L, "paciente@mediconecta.com", ServicioDeUsuarios.ROL_PACIENTE);
        profesional = usuario(2L, "profesional@mediconecta.com", ServicioDeUsuarios.ROL_PROFESIONAL);
        servicio = new ServicioDeTurnos(turnoDAO, expirador, servicioDeUsuarios, eventoReserva,
                eventoConfirmacion, eventoCancelacion, jmsContext);
        // Los @Resource los inyecta el contenedor despues del constructor.
        inyectar(servicio, "contexto", contexto);
        inyectar(servicio, "topicoTurnoConfirmado", topicoTurnoConfirmado);

        Principal principal = paciente::getEmail;
        when(contexto.getCallerPrincipal()).thenReturn(principal);
        when(servicioDeUsuarios.obtenerPorEmail(paciente.getEmail())).thenReturn(paciente);
        when(contexto.isCallerInRole(ServicioDeUsuarios.ROL_ADMINISTRADOR)).thenReturn(false);
        when(jmsContext.createMapMessage()).thenReturn(mock(MapMessage.class));
        when(jmsContext.createProducer()).thenReturn(productor);
    }

    // ---- Obra social caida: se reserva con la cobertura pendiente ----------------

    @Test
    void conLaObraSocialCaidaLaReservaSigueConElCopagoProvisorioIgualAlArancel() throws Exception {
        Turno turno = turnoDisponible();
        when(turnoDAO.buscarParaActualizar(TURNO_ID)).thenReturn(turno);
        SistemaDeObraSocial legadoCaido = mock(SistemaDeObraSocial.class);
        when(legadoCaido.autorizar(any(), any(), any()))
                .thenThrow(new ObraSocialNoDisponibleException("timeout de 5 s"));
        AutorizacionDAO autorizaciones = mock(AutorizacionDAO.class);
        eventoReserva.observadoPor(observadorDeCobertura(legadoCaido, autorizaciones)::alReservar);

        Turno reservado = servicio.reservarTurno(TURNO_ID);

        assertEquals(EstadoTurno.EN_HOLD, reservado.getEstado());
        assertSame(paciente, reservado.getPaciente());
        assertTrue(reservado.isCoberturaPendiente());
        assertEquals(Boolean.FALSE, reservado.getCoberturaAutorizada());
        assertEquals(Prestacion.CONSULTA.getArancel(), reservado.getCopago());
        assertNull(reservado.getNumeroAutorizacion());
        verify(autorizaciones, never()).guardar(any());
        verify(expirador).programar(TURNO_ID, ExpiradorDeHolds.DURACION_HOLD_MS);
    }

    @Test
    void conLaObraSocialDeVueltaLaReservaQuedaConLaCoberturaValidada() throws Exception {
        Turno turno = turnoDisponible();
        when(turnoDAO.buscarParaActualizar(TURNO_ID)).thenReturn(turno);
        SistemaDeObraSocial legado = mock(SistemaDeObraSocial.class);
        when(legado.autorizar(any(), any(), any())).thenReturn(new ar.edu.uade.da2.mediconecta
                .obrassociales.negocio.Cobertura(true, 70, new BigDecimal("6000.00"), "AUT-1", "ok"));
        eventoReserva.observadoPor(observadorDeCobertura(legado, mock(AutorizacionDAO.class))::alReservar);

        Turno reservado = servicio.reservarTurno(TURNO_ID);

        assertFalse(reservado.isCoberturaPendiente());
        assertEquals(new BigDecimal("6000.00"), reservado.getCopago());
        assertEquals("AUT-1", reservado.getNumeroAutorizacion());
    }

    @Test
    void confirmarConLaCoberturaPendienteYLaObraSocialCaidaNoCobraYElTurnoSigueReservado()
            throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.PRESENCIAL);
        turno.setCoberturaPendiente(true);
        turno.setCopago(Prestacion.CONSULTA.getArancel());
        prepararConfirmacion(turno);
        ServicioDeObrasSocialesLocal obrasSociales = mock(ServicioDeObrasSocialesLocal.class);
        when(obrasSociales.revalidarCobertura(TURNO_ID, paciente.getId(), Prestacion.CONSULTA))
                .thenThrow(new ObraSocialNoDisponibleException("sin respuesta"));
        ServicioDePagosLocal pagos = mock(ServicioDePagosLocal.class);
        eventoConfirmacion.observadoPor(observadorDeRevalidacion(obrasSociales)::alConfirmar);
        eventoConfirmacion.observadoPor(observadorDeCobro(pagos)::alConfirmar);

        ObraSocialNoDisponibleException e = assertThrows(ObraSocialNoDisponibleException.class,
                () -> servicio.confirmarTurno(TURNO_ID, "tok_visa_demo"));

        assertTrue(e.getMessage().contains("sigue reservado"));
        verify(pagos, never()).cobrar(any());
        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
        verify(expirador, never()).cancelar(anyLong());
    }

    @Test
    void confirmarConLaObraSocialDeVueltaCobraElCopagoRealYNoElProvisorio() throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.PRESENCIAL);
        turno.setCoberturaPendiente(true);
        turno.setCopago(Prestacion.CONSULTA.getArancel());
        prepararConfirmacion(turno);
        ServicioDeObrasSocialesLocal obrasSociales = mock(ServicioDeObrasSocialesLocal.class);
        when(obrasSociales.revalidarCobertura(TURNO_ID, paciente.getId(), Prestacion.CONSULTA))
                .thenAnswer(invocacion -> {
                    // Lo que hace ServicioDeTurnos.aplicarCoberturaRevalidada.
                    turno.setCopago(new BigDecimal("6000.00"));
                    turno.setCoberturaPendiente(false);
                    return true;
                });
        ServicioDePagosLocal pagos = mock(ServicioDePagosLocal.class);
        when(pagos.cobrar(any())).thenReturn(pagoAprobado());
        eventoConfirmacion.observadoPor(observadorDeRevalidacion(obrasSociales)::alConfirmar);
        eventoConfirmacion.observadoPor(observadorDeCobro(pagos)::alConfirmar);

        Turno confirmado = servicio.confirmarTurno(TURNO_ID, "tok_visa_demo");

        assertEquals(EstadoTurno.CONFIRMADO, confirmado.getEstado());
        var cobro = ArgumentCaptor.forClass(ar.edu.uade.da2.mediconecta.pagos.negocio.CobroDTO.class);
        verify(pagos).cobrar(cobro.capture());
        assertEquals(new BigDecimal("6000.00"), cobro.getValue().getMonto());
    }

    @Test
    void unTurnoConLaCoberturaValidadaNoVuelveAPreguntarleALaObraSocial() throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.PRESENCIAL);
        prepararConfirmacion(turno);
        ServicioDeObrasSocialesLocal obrasSociales = mock(ServicioDeObrasSocialesLocal.class);
        eventoConfirmacion.observadoPor(observadorDeRevalidacion(obrasSociales)::alConfirmar);

        servicio.confirmarTurno(TURNO_ID);

        verify(obrasSociales, never()).revalidarCobertura(any(), any(), any());
    }

    // ---- Proveedor de video caido: se confirma sin sala --------------------------

    @Test
    void conElVideoCaidoElTurnoDeTelemedicinaSeConfirmaConLaSalaPendiente() throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.TELEMEDICINA);
        prepararConfirmacion(turno);
        ProveedorDeVideoAdapter videoCaido = mock(ProveedorDeVideoAdapter.class);
        when(videoCaido.crearSala(anyLong(), any()))
                .thenThrow(new ProveedorDeVideoNoDisponibleException("timeout de 5 s"));
        SesionVideoDAO sesiones = mock(SesionVideoDAO.class);
        eventoConfirmacion.observadoPor(observadorDeSala(videoCaido, sesiones, turno)::alConfirmar);

        Turno confirmado = servicio.confirmarTurno(TURNO_ID);

        assertEquals(EstadoTurno.CONFIRMADO, confirmado.getEstado());
        ArgumentCaptor<SesionVideo> guardada = ArgumentCaptor.forClass(SesionVideo.class);
        verify(sesiones).guardar(guardada.capture());
        assertEquals(EstadoSesionVideo.PENDIENTE, guardada.getValue().getEstado());
        assertNull(guardada.getValue().getEnlacePaciente());
        assertEquals(TURNO_ID, guardada.getValue().getTurnoId());
        // La confirmacion llego hasta el final: se cancelo el hold y salio el aviso.
        verify(expirador).cancelar(TURNO_ID);
        verify(productor).send(any(Topic.class), any(MapMessage.class));
    }

    @Test
    void unaSalaRechazadaPorElProveedorSigueFallandoLaConfirmacion() throws Exception {
        // Solo la caida degrada: un 4xx (409) es un pedido que el proveedor no
        // acepta, y confirmar sin sala no lo arregla.
        Turno turno = turnoEnHold(ModalidadTurno.TELEMEDICINA);
        prepararConfirmacion(turno);
        ProveedorDeVideoAdapter proveedor = mock(ProveedorDeVideoAdapter.class);
        when(proveedor.crearSala(anyLong(), any())).thenThrow(
                new ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException("rechazada"));
        eventoConfirmacion.observadoPor(
                observadorDeSala(proveedor, mock(SesionVideoDAO.class), turno)::alConfirmar);

        assertThrows(ar.edu.uade.da2.mediconecta.comun.negocio.ConflictoDeNegocioException.class,
                () -> servicio.confirmarTurno(TURNO_ID));

        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
    }

    // ---- Pasarela caida: no se cobra a ciegas, el turno sigue reservado ----------

    @Test
    void conLaPasarelaCaidaElTurnoSigueReservadoSinCobrarYSeOfreceReintentar() throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.PRESENCIAL);
        turno.setCopago(new BigDecimal("6000.00"));
        prepararConfirmacion(turno);
        ServicioDePagosLocal pagos = mock(ServicioDePagosLocal.class);
        when(pagos.cobrar(any())).thenThrow(new PasarelaNoDisponibleException("timeout de 5 s"));
        eventoConfirmacion.observadoPor(observadorDeCobro(pagos)::alConfirmar);

        TurnoReservadoSinCobroException e = assertThrows(TurnoReservadoSinCobroException.class,
                () -> servicio.confirmarTurno(TURNO_ID, "tok_visa_demo"));

        // Sigue siendo un 502 para quien ya lo manejaba, y dice lo que el paciente necesita.
        assertTrue(e instanceof PasarelaNoDisponibleException);
        assertEquals(TURNO_ID, e.getTurnoId());
        assertNotNull(e.getReservaVenceEn());
        assertTrue(e.getMessage().contains("sigue reservado"));
        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
        verify(expirador, never()).cancelar(anyLong());
        verify(turnoDAO, never()).actualizar(any());
    }

    @Test
    void unCobroIncierto_noOfreceReintentarPorqueQuizaYaSeCobro() throws Exception {
        Turno turno = turnoEnHold(ModalidadTurno.PRESENCIAL);
        turno.setCopago(new BigDecimal("6000.00"));
        prepararConfirmacion(turno);
        ServicioDePagosLocal pagos = mock(ServicioDePagosLocal.class);
        when(pagos.cobrar(any())).thenThrow(new CobroInciertoException("sin respuesta", null));
        eventoConfirmacion.observadoPor(observadorDeCobro(pagos)::alConfirmar);

        CobroInciertoException e = assertThrows(CobroInciertoException.class,
                () -> servicio.confirmarTurno(TURNO_ID, "tok_visa_demo"));

        assertFalse(((Object) e) instanceof TurnoReservadoSinCobroException);
        assertEquals(EstadoTurno.EN_HOLD, turno.getEstado());
    }

    // ---- helpers ---------------------------------------------------------------

    private void prepararConfirmacion(Turno turno) {
        when(turnoDAO.buscarParaActualizar(TURNO_ID)).thenReturn(turno);
        when(turnoDAO.actualizar(turno)).thenReturn(turno);
    }

    private Turno turnoDisponible() {
        Turno turno = new Turno(profesional, LocalDateTime.now().plusDays(2));
        turno.setId(TURNO_ID);
        return turno;
    }

    private Turno turnoEnHold(ModalidadTurno modalidad) {
        Turno turno = new Turno(profesional, LocalDateTime.now().plusDays(2), modalidad, null);
        turno.setId(TURNO_ID);
        turno.setPaciente(paciente);
        TurnoTestSupport.forzarEstado(turno, EstadoTurno.EN_HOLD);
        turno.setInicioHold(LocalDateTime.now());
        return turno;
    }

    private static ar.edu.uade.da2.mediconecta.pagos.datos.Pago pagoAprobado() {
        var pago = new ar.edu.uade.da2.mediconecta.pagos.datos.Pago(TURNO_ID, new BigDecimal("6000.00"), "ARS");
        pago.setEstado(ar.edu.uade.da2.mediconecta.pagos.datos.EstadoPago.APROBADO);
        return pago;
    }

    /** La reserva real: CoberturaEnLaReserva -> ServicioDeObrasSociales -> adaptador SOAP (doble). */
    private CoberturaEnLaReserva observadorDeCobertura(SistemaDeObraSocial legado, AutorizacionDAO autorizaciones)
            throws Exception {
        AfiliacionDAO afiliaciones = mock(AfiliacionDAO.class);
        when(afiliaciones.buscarPorPaciente(paciente.getId()))
                .thenReturn(new AfiliacionDePaciente(paciente.getId(), "30333444", "OS-2002"));
        ServicioDeUsuariosLocal usuarios = mock(ServicioDeUsuariosLocal.class);
        when(usuarios.obtenerUsuario(paciente.getId())).thenReturn(paciente);

        ServicioDeObrasSociales obrasSociales = new ServicioDeObrasSociales();
        inyectar(obrasSociales, "obraSocial", legado);
        inyectar(obrasSociales, "afiliacionDAO", afiliaciones);
        inyectar(obrasSociales, "autorizacionDAO", autorizaciones);
        inyectar(obrasSociales, "servicioDeUsuarios", usuarios);

        CoberturaEnLaReserva observador = new CoberturaEnLaReserva();
        inyectar(observador, "obrasSociales", obrasSociales);
        return observador;
    }

    private static CoberturaAlConfirmar observadorDeRevalidacion(ServicioDeObrasSocialesLocal obrasSociales)
            throws Exception {
        CoberturaAlConfirmar observador = new CoberturaAlConfirmar();
        inyectar(observador, "obrasSociales", obrasSociales);
        return observador;
    }

    private static CobroAlConfirmar observadorDeCobro(ServicioDePagosLocal pagos) throws Exception {
        CobroAlConfirmar observador = new CobroAlConfirmar();
        inyectar(observador, "servicioDePagos", pagos);
        return observador;
    }

    /** La confirmacion real: SalaAlConfirmar -> ServicioDeTelemedicina -> proveedor de video (doble). */
    private SalaAlConfirmar observadorDeSala(ProveedorDeVideoAdapter proveedor, SesionVideoDAO sesiones,
            Turno turno) throws Exception {
        ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal turnos =
                mock(ar.edu.uade.da2.mediconecta.turnos.negocio.ServicioDeTurnosLocal.class);
        when(turnos.obtenerTurnoParaActualizar(TURNO_ID)).thenReturn(turno);

        ServicioDeTelemedicina telemedicina = new ServicioDeTelemedicina();
        inyectar(telemedicina, "sesionDAO", sesiones);
        inyectar(telemedicina, "proveedor", proveedor);
        inyectar(telemedicina, "servicioDeTurnos", turnos);
        inyectar(telemedicina, "servicioDeUsuarios", servicioDeUsuarios);
        inyectar(telemedicina, "contexto", contexto);

        SalaAlConfirmar observador = new SalaAlConfirmar();
        inyectar(observador, "servicioDeTelemedicina", telemedicina);
        return observador;
    }

    private static Usuario usuario(Long id, String email, String rol) {
        Usuario usuario = new Usuario("Nombre", email, rol, "hash");
        usuario.setId(id);
        return usuario;
    }

    private static void assertSame(Object esperado, Object obtenido) {
        org.junit.jupiter.api.Assertions.assertSame(esperado, obtenido);
    }

    private static void inyectar(Object destino, String campo, Object valor) throws Exception {
        Field field = destino.getClass().getDeclaredField(campo);
        field.setAccessible(true);
        field.set(destino, valor);
    }
}
