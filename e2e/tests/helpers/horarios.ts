function dosDigitos(n: number): string {
  return String(n).padStart(2, '0')
}

export interface Horario {
  /** AAAA-MM-DD, para el input de fecha de la agenda. */
  fecha: string
  /** HH:MM, para el input de hora y para ubicar el turno en las pantallas. */
  hora: string
  /** Dia del mes (sin cero a la izquierda), para ubicar el boton del dia en "Reservar un turno". */
  diaDelMes: number
}

/**
 * Horario de "mañana" (nunca hoy: evita el caso límite de una hora que ya
 * pasó mientras corre el test), en una franja de atención de 8:00 a 19:59
 * (720 minutos posibles).
 *
 * El minuto es al azar, no derivado de la hora de reloj: ServicioDeTurnos
 * rechaza con 409 ("una franja por horario") abrir dos veces el mismo
 * minuto para el mismo profesional el mismo día, y una base atada al reloj
 * (primero minutos del día, después segundos desde epoch) terminaba
 * chocando contra una corrida anterior sobre el mismo volumen de Docker
 * cuando la suite se corre muchas veces en poco tiempo (lo normal al
 * depurarla). Al azar, la chance de elegir un minuto ya usado por este
 * profesional es ~1/720 por corrida, independiente de cuándo se la invoque.
 *
 * offsetDeMinutos separa además escenarios que abren disponibilidad del
 * MISMO profesional en la MISMA corrida, para que nunca caigan en el
 * horario exacto. Escenarios con profesionales distintos no lo necesitan:
 * sus agendas ya son independientes.
 */
export function horarioDeManana(offsetDeMinutos = 0): Horario {
  const ahora = new Date()
  const manana = new Date(ahora.getTime() + 24 * 60 * 60 * 1000)

  const base = Math.floor(Math.random() * 720)
  const indice = (((base + offsetDeMinutos) % 720) + 720) % 720
  const hora = 8 + Math.floor(indice / 60)
  const minuto = indice % 60

  return {
    fecha: `${manana.getFullYear()}-${dosDigitos(manana.getMonth() + 1)}-${dosDigitos(manana.getDate())}`,
    hora: `${dosDigitos(hora)}:${dosDigitos(minuto)}`,
    diaDelMes: manana.getDate(),
  }
}
