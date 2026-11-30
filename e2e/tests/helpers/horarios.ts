function dosDigitos(n: number): string {
  return String(n).padStart(2, '0')
}

const ZONA_SERVIDOR = 'America/Argentina/Buenos_Aires'

/**
 * El día de "mañana", calculado en la zona del servidor (ver el comentario
 * de horarioDeManana), no en la del proceso de Node que corre Playwright.
 * new Date().getDate() lee la zona LOCAL del proceso: en un runner de CI en
 * UTC, de noche en Argentina (UTC-3) esa lectura ya cae en el día
 * siguiente, y "mañana" termina siendo un día de más. Se leen año/mes/día
 * con Intl en la zona del servidor y se les suma un día en UTC (sin
 * reinterpretarlos en ninguna zona local), para que el resultado no dependa
 * de en qué zona corra el proceso de pruebas.
 */
function fechaDeManana(): { anio: number; mes: number; dia: number } {
  const formato = new Intl.DateTimeFormat('en-CA', {
    timeZone: ZONA_SERVIDOR,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  })
  const [anio, mes, dia] = formato.format(new Date()).split('-').map(Number)
  const masUnDia = new Date(Date.UTC(anio, mes - 1, dia + 1))
  return { anio: masUnDia.getUTCFullYear(), mes: masUnDia.getUTCMonth() + 1, dia: masUnDia.getUTCDate() }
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
  const { anio, mes, dia } = fechaDeManana()

  const base = Math.floor(Math.random() * 720)
  const indice = (((base + offsetDeMinutos) % 720) + 720) % 720
  const hora = 8 + Math.floor(indice / 60)
  const minuto = indice % 60

  return {
    fecha: `${anio}-${dosDigitos(mes)}-${dosDigitos(dia)}`,
    hora: `${dosDigitos(hora)}:${dosDigitos(minuto)}`,
    diaDelMes: dia,
  }
}
