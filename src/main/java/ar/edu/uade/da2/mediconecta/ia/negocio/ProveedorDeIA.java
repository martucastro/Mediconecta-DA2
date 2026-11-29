package ar.edu.uade.da2.mediconecta.ia.negocio;

/**
 * Patron Adapter (como ProveedorDeVideoAdapter y ADR 0004): el contrato que
 * ServicioDeIA espera de cualquier modelo de lenguaje. Recibe solo el texto de
 * los sintomas, sin ningun dato del paciente (ADR 0011).
 */
public interface ProveedorDeIA {

    /**
     * Pide la sugerencia al modelo y devuelve su respuesta tal cual (el JSON
     * que pidio el esquema). No la valida: eso lo hace siempre GuardrailDeSalida.
     *
     * @throws IANoDisponibleException si no hay modelo configurado, el circuito
     *         esta abierto, la llamada falla o vence, o el modelo se niega.
     */
    String sugerir(String sintomas);
}
