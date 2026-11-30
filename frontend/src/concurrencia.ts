// Encabezados de concurrencia de la API de turnos (SCRUM-141).
//
// Idempotency-Key: reservar y confirmar no son idempotentes. Si se corta la red
// a mitad de camino, el paciente no sabe si el pedido llego; al reintentar con
// la MISMA clave, el backend devuelve la respuesta que ya habia dado en vez de
// reservar o cobrar el copago otra vez.
//
// If-Match: confirmar y cancelar mandan la version del turno que se esta
// mostrando. Si el turno cambio en el medio (vencio el hold, se confirmo en
// otra pestaña), el backend responde 412 en vez de actuar sobre un estado que
// el paciente no vio.

import { vencimientoDelHold } from './proximoTurno'
import { type TurnoDTO } from './turnoEnHold'

/**
 * Una clave por operacion logica ("reservar el turno 5", "confirmar el turno 5
 * con este medio de pago"). La operacion reusa su clave en cada reintento hasta
 * que sale bien; ahi se olvida, y la proxima vez que se haga la misma operacion
 * es un pedido nuevo con una clave nueva.
 *
 * La operacion tiene que incluir todos los datos que viajan en el cuerpo: si el
 * paciente cambia el medio de pago, es otra operacion y otra clave. Con la
 * misma clave y otro cuerpo el backend responderia 422.
 *
 * Despues de un error tambien se reusa: el backend no guarda las respuestas con
 * error, asi que el reintento se vuelve a ejecutar. La clave no evita un doble
 * cobro: si la confirmacion respondio 502 porque la pasarela no contesto, el
 * pago queda INCIERTO y el backend rechaza (409) volver a confirmar ese turno
 * hasta que un administrador lo concilie.
 */
export class ClavesDeIdempotencia {
  private readonly claves = new Map<string, string>()
  private readonly generar: () => string

  constructor(generar: () => string = () => crypto.randomUUID()) {
    this.generar = generar
  }

  para(operacion: string): string {
    let clave = this.claves.get(operacion)
    if (clave === undefined) {
      clave = this.generar()
      this.claves.set(operacion, clave)
    }
    return clave
  }

  /** La operacion salio bien: la proxima vez es un pedido nuevo. */
  olvidar(operacion: string): void {
    this.claves.delete(operacion)
  }
}

/**
 * If-Match con la version del turno, como la devuelve el ETag ("3"). Sin
 * version (un turno guardado por una version vieja del frontend) no se manda
 * precondicion y el backend actua como antes.
 */
export function encabezadoIfMatch(turno: Pick<TurnoDTO, 'version'>): Record<string, string> {
  return turno.version == null ? {} : { 'If-Match': `"${turno.version}"` }
}

/**
 * Despues de un 412, si el turno releido sigue siendo un hold vigente del mismo
 * paciente (DEF-22, SCRUM-386).
 *
 * Un 412 dice que la version cambio, no que el hold se perdio: el proceso que
 * revalida la cobertura (SCRUM-146) ajusta el copago de un hold vigente y sube
 * la version. En ese caso el paciente tiene que ver los datos nuevos y volver a
 * confirmar, no perder la reserva. Solo si el turno ya no esta EN_HOLD, es de
 * otro paciente o el hold vencio, se trata como antes: la reserva termino.
 */
export function holdSigueVigente(original: TurnoDTO, actual: TurnoDTO, ahora: number): boolean {
  if (actual.estado !== 'EN_HOLD') return false
  if (original.pacienteId != null && actual.pacienteId !== original.pacienteId) return false
  const vence = vencimientoDelHold(actual)
  return vence !== null && vence > ahora
}
