import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { api, ApiError } from '../api'
import { ClavesDeIdempotencia } from '../concurrencia'
import { aDate, claveDelDia, formatearHora, inicioDelDia, parsearFechaHora, soloFuturos } from '../fechas'
import { paginar } from '../paginado'
import Paginador from './Paginador'
import { guardarTurnoEnHold, type TurnoDTO } from '../turnoEnHold'
import { ASSETS } from '../rutas'
import { useTitulo } from '../useTitulo'
import {
  etiquetaEspecialidad,
  filtrarPorEspecialidad,
  textoProfesional,
  type Especialidad,
  type ProfesionalDTO,
} from '../especialidad'
import PanelEspecialidad from './PanelEspecialidad'

const DIAS_ABREV = ['DOM', 'LUN', 'MAR', 'MIE', 'JUE', 'VIE', 'SAB']
const DIAS_LARGO = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado']
const MESES = [
  'enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio',
  'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre',
]

function etiquetaCorta(fecha: Date): { abreviatura: string; numero: number } {
  return { abreviatura: DIAS_ABREV[fecha.getDay()], numero: fecha.getDate() }
}

function etiquetaLarga(fecha: Date): string {
  return `${DIAS_LARGO[fecha.getDay()]} ${fecha.getDate()} de ${MESES[fecha.getMonth()]}`
}

// Todos los turnos de esta pantalla ya pasaron por soloFuturos: tienen una
// fecha legible, de ahi los "!" aca y en agruparPorDia.
function horaDelTurno(turno: TurnoDTO): string {
  return formatearHora(parsearFechaHora(turno.fechaHora)!)
}

/**
 * Agrupa los turnos por dia. El Map conserva el orden de inserccion, y como
 * se recorren ya ordenados por fechaHora, las claves quedan en orden
 * cronologico sin tener que ordenarlas aparte.
 */
function agruparPorDia(turnos: TurnoDTO[]): Map<string, TurnoDTO[]> {
  const grupos = new Map<string, TurnoDTO[]>()
  const ordenados = [...turnos].sort((a, b) => a.fechaHora.localeCompare(b.fechaHora))
  for (const turno of ordenados) {
    const clave = claveDelDia(aDate(parsearFechaHora(turno.fechaHora)!))
    const grupo = grupos.get(clave)
    if (grupo) grupo.push(turno)
    else grupos.set(clave, [turno])
  }
  return grupos
}

export default function DisponibilidadPage() {
  useTitulo('Disponibilidad')
  const navigate = useNavigate()
  // Al liberar un hold, HoldPage vuelve aca con el profesional que se estaba
  // mirando, para no tener que elegirlo de nuevo.
  const { state } = useLocation()

  const [profesionales, setProfesionales] = useState<ProfesionalDTO[] | null>(null)
  const [profesionalId, setProfesionalId] = useState<number | null>(
    () => (state as { profesionalId?: number } | null)?.profesionalId ?? null,
  )
  // Especialidad sugerida por el asistente (SCRUM-144); null = todos.
  const [especialidad, setEspecialidad] = useState<Especialidad | null>(null)
  const [turnos, setTurnos] = useState<TurnoDTO[] | null>(null)
  const [diaSeleccionado, setDiaSeleccionado] = useState<string | null>(null)
  // La pagina es de un dia: cualquier cambio de dia (boton, otro profesional,
  // refresco) vuelve a la pagina 1 sin tener que resetearla en cada lugar.
  const [paginaHorarios, setPaginaHorarios] = useState<{ dia: string | null; n: number }>({ dia: null, n: 0 })
  const [turnoSeleccionado, setTurnoSeleccionado] = useState<TurnoDTO | null>(null)
  const [error, setError] = useState('')
  const [reservando, setReservando] = useState(false)
  // Guarda sincronica contra el doble clic: el estado de React recien cambia
  // en el proximo render, y dos clics seguidos llegan antes de que el boton
  // se deshabilite.
  const enviando = useRef(false)
  // Idempotency-Key de la reserva (SCRUM-141): si se corta la red, reintentar
  // la reserva del mismo turno manda la misma clave y no reserva dos veces.
  const clavesDeReserva = useRef(new ClavesDeIdempotencia())

  useEffect(() => {
    api<ProfesionalDTO[]>('/usuarios/profesionales')
      .then(setProfesionales)
      .catch((err: unknown) => {
        setError(err instanceof Error ? err.message : 'No se pudieron cargar los profesionales')
        setProfesionales([])
      })
  }, [])

  // Al cambiar de profesional se vuelve a pedir su disponibilidad. El reset
  // de la seleccion anterior (dia y horario eran de otro profesional) vive en
  // el onChange del select y no aca: un efecto no deberia setState de forma
  // sincronica en su cuerpo, solo al reaccionar a lo que resuelve el fetch.
  useEffect(() => {
    if (profesionalId === null) return
    let cancelado = false
    api<TurnoDTO[]>(`/turnos?profesionalId=${profesionalId}`)
      .then((todos) => {
        if (cancelado) return
        // Las franjas que ya empezaron no se pueden reservar (el backend da 409).
        const disponibles = soloFuturos(todos, Date.now())
        setTurnos(disponibles)
        setDiaSeleccionado([...agruparPorDia(disponibles).keys()][0] ?? null)
      })
      .catch((err: unknown) => {
        if (cancelado) return
        setError(err instanceof Error ? err.message : 'No se pudieron cargar los turnos')
        setTurnos([])
      })
    return () => {
      cancelado = true
    }
  }, [profesionalId])

  // El dia, el horario y los turnos mostrados eran del profesional anterior:
  // sin este reset, "Reservar" tomaria un turno de otro profesional.
  function elegirProfesional(id: number | null) {
    setProfesionalId(id)
    setTurnos(null)
    setDiaSeleccionado(null)
    setTurnoSeleccionado(null)
    setError('')
  }

  // Si el profesional elegido no es de la especialidad sugerida, se lo
  // deselecciona: el select no puede mostrar una opcion que ya no lista.
  function filtrarEspecialidad(sugerida: Especialidad) {
    setEspecialidad(sugerida)
    const elegido = profesionales?.find((p) => p.id === profesionalId)
    if (elegido && elegido.especialidad !== sugerida) elegirProfesional(null)
  }

  async function reservar() {
    if (!turnoSeleccionado || profesionalId === null || enviando.current) return
    enviando.current = true
    setReservando(true)
    setError('')
    const operacion = `reservar:${turnoSeleccionado.id}`
    try {
      const turno = await api<TurnoDTO>('/turnos', {
        method: 'POST',
        headers: { 'Idempotency-Key': clavesDeReserva.current.para(operacion) },
        body: JSON.stringify({ turnoId: turnoSeleccionado.id }),
      })
      clavesDeReserva.current.olvidar(operacion)
      guardarTurnoEnHold(turno)
      navigate('/hold')
      return
    } catch (err) {
      setError(err instanceof Error ? err.message : 'No se pudo reservar el turno')
      if (err instanceof ApiError && err.estado === 409) {
        // Otro paciente se quedo con el turno primero: se refresca la grilla
        // para que no siga mostrando un horario que ya no existe.
        try {
          const disponibles = soloFuturos(await api<TurnoDTO[]>(`/turnos?profesionalId=${profesionalId}`), Date.now())
          setTurnos(disponibles)
          setTurnoSeleccionado(null)
          // Si el dia elegido se quedo sin turnos, se pasa al siguiente que
          // tenga (o al ultimo, si no hay ninguno despues). Las claves son
          // AAAA-MM-DD, asi que compararlas como texto respeta el orden.
          const diasConTurnos = [...agruparPorDia(disponibles).keys()]
          setDiaSeleccionado((dia) => {
            if (dia === null || diasConTurnos.includes(dia)) return dia ?? diasConTurnos[0] ?? null
            return diasConTurnos.find((d) => d > dia) ?? diasConTurnos.at(-1) ?? null
          })
        } catch {
          // si tampoco se puede refrescar, se deja visible el error de la reserva
        }
      }
    } finally {
      enviando.current = false
      setReservando(false)
    }
  }

  const profesionalElegido = profesionales?.find((p) => p.id === profesionalId)
  const nombreProfesional = profesionalElegido?.nombre
  const visibles = profesionales ? filtrarPorEspecialidad(profesionales, especialidad) : null
  const grupos = turnos ? agruparPorDia(turnos) : new Map<string, TurnoDTO[]>()
  const dias = [...grupos.keys()]
  const turnosDelDia = diaSeleccionado ? grupos.get(diaSeleccionado) ?? [] : []
  const horarios = paginar(turnosDelDia, paginaHorarios.dia === diaSeleccionado ? paginaHorarios.n : 0)

  return (
    <>
      <header className="topbar">
        <Link className="wordmark" to="/home">
          <img src={ASSETS.logo} alt="" />
          MediConecta
        </Link>
        <nav className="nav">
          <Link to="/home">Mis turnos</Link>
          <Link to="/historia">Mi historia clínica</Link>
          <Link to="/notificaciones">Notificaciones</Link>
          <img className="avatar" src={ASSETS.avatar} alt="" />
        </nav>
        <img className="avatar m" src={ASSETS.avatar} alt="" />
      </header>

      <main className="content avail">
        <Link className="muted" to="/home" style={{ fontSize: 14, fontWeight: 500 }}>← Volver al inicio</Link>
        {/* Titulo fijo de la pantalla (SCRUM-154): antes el unico h1 era el
            nombre del profesional, y hasta elegir uno la pantalla no tenia
            titulo principal. */}
        <h1 className="h1">Reservar un turno</h1>

        <PanelEspecialidad onSugerencia={filtrarEspecialidad} />

        <section className="field" style={{ maxWidth: 360 }}>
          <label htmlFor="profesional">PROFESIONAL</label>
          <select
            className="input"
            id="profesional"
            value={profesionalId ?? ''}
            onChange={(e) => elegirProfesional(e.target.value ? Number(e.target.value) : null)}
          >
            <option value="">Elegí un profesional</option>
            {visibles?.map((p) => (
              <option key={p.id} value={p.id}>{textoProfesional(p)}</option>
            ))}
          </select>
          {especialidad && (
            <p className="muted ia-filtro">
              Mostrando profesionales de {etiquetaEspecialidad(especialidad)}.{' '}
              <button type="button" className="btn" onClick={() => setEspecialidad(null)}>
                Ver todos los profesionales
              </button>
            </p>
          )}
        </section>

        {especialidad && visibles?.length === 0 && profesionales && profesionales.length > 0 && (
          <p className="muted">No hay profesionales de {etiquetaEspecialidad(especialidad)} por el momento.</p>
        )}

        {profesionales === null && <p className="muted">Cargando profesionales…</p>}
        {profesionales?.length === 0 && (
          <p className="muted">No hay profesionales disponibles por el momento.</p>
        )}

        {error && (
          <p className="muted" role="alert" style={{ color: 'var(--accent)' }}>{error}</p>
        )}

        {profesionalId !== null && nombreProfesional && (
          <article className="card person">
            <img className="avatar" src={ASSETS.avatar} alt="" />
            <div className="stack grow" style={{ gap: 5 }}>
              <h2 className="person-name">{nombreProfesional}</h2>
              {etiquetaEspecialidad(profesionalElegido?.especialidad) && (
                <span className="tag tag-soft" style={{ alignSelf: 'flex-start' }}>
                  {etiquetaEspecialidad(profesionalElegido?.especialidad)}
                </span>
              )}
            </div>
          </article>
        )}

        {profesionalId !== null && turnos === null && <p className="muted">Cargando turnos…</p>}
        {profesionalId !== null && turnos?.length === 0 && (
          <p className="muted">Este profesional no tiene turnos disponibles por el momento.</p>
        )}

        {dias.length > 0 && (
          <>
            <section className="stack" style={{ gap: 14 }}>
              <h2 className="h2">Elegí un horario</h2>
              <div className="days" data-single-select>
                {dias.map((clave) => {
                  const { abreviatura, numero } = etiquetaCorta(inicioDelDia(clave))
                  return (
                    <button
                      key={clave}
                      type="button"
                      className="day-btn"
                      aria-pressed={clave === diaSeleccionado}
                      onClick={() => {
                        setDiaSeleccionado(clave)
                        setTurnoSeleccionado(null)
                      }}
                    >
                      <small>{abreviatura}</small>
                      <span>{numero}</span>
                    </button>
                  )
                })}
              </div>
            </section>

            <section className="stack" style={{ gap: 14 }}>
              <p className="muted" style={{ fontWeight: 500 }}>
                {diaSeleccionado && etiquetaLarga(inicioDelDia(diaSeleccionado))} · {turnosDelDia.length} {turnosDelDia.length === 1 ? 'turno disponible' : 'turnos disponibles'}
              </p>
              <div className="slots" data-single-select>
                {horarios.items.map((turno) => (
                  <button
                    key={turno.id}
                    type="button"
                    className="slot"
                    aria-pressed={turno.id === turnoSeleccionado?.id}
                    onClick={() => setTurnoSeleccionado(turno)}
                  >
                    {horaDelTurno(turno)}
                    <small className="slot-modalidad">
                      {turno.modalidad === 'TELEMEDICINA' ? 'Telemedicina' : 'Presencial'}
                    </small>
                  </button>
                ))}
              </div>
              <Paginador
                pagina={horarios.pagina}
                totalPaginas={horarios.totalPaginas}
                onCambiar={(n) => setPaginaHorarios({ dia: diaSeleccionado, n })}
              />
            </section>

            <button
              id="reserve"
              type="button"
              className="btn btn-primary btn-lg"
              style={{ alignSelf: 'flex-start' }}
              disabled={!turnoSeleccionado || reservando}
              onClick={reservar}
            >
              {reservando
                ? 'Reservando…'
                : turnoSeleccionado
                  ? `Reservar ${horaDelTurno(turnoSeleccionado)} hs`
                  : 'Elegí un horario'}
            </button>
          </>
        )}
      </main>
    </>
  )
}
