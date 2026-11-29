import { useEffect, useRef, useState, type FormEvent } from 'react'
import {
  etiquetaEspecialidad,
  MAX_SINTOMAS,
  mensajeDeErrorIA,
  sugerirEspecialidad,
  type Especialidad,
  type SugerenciaDTO,
} from '../especialidad'

/** La sugerencia del asistente. La explicacion se muestra como texto: React la escapa. */
export function ResultadoEspecialidad({ sugerencia }: { sugerencia: SugerenciaDTO }) {
  const titulo = useRef<HTMLHeadingElement>(null)

  // Al llegar el resultado se lleva el foco ahi, para que teclado y lector de
  // pantalla no tengan que buscarlo.
  useEffect(() => {
    titulo.current?.focus()
  }, [sugerencia])

  return (
    <div className="stack" style={{ gap: 10 }}>
      {sugerencia.urgente && (
        <p className="ia-urgente" role="alert">
          Por lo que contás, no esperes un turno: andá a una guardia o llamá al 107 (emergencias).
        </p>
      )}
      <h3 className="person-name" ref={titulo} tabIndex={-1}>
        Te sugerimos: {etiquetaEspecialidad(sugerencia.especialidad)}
      </h3>
      <p>{sugerencia.explicacion}</p>
      {sugerencia.fuente === 'RESPALDO' && (
        <p className="muted">El asistente no está disponible ahora, así que esta sugerencia es aproximada.</p>
      )}
    </div>
  )
}

export default function PanelEspecialidad({ onSugerencia }: { onSugerencia: (e: Especialidad) => void }) {
  const [sintomas, setSintomas] = useState('')
  const [cargando, setCargando] = useState(false)
  const [sugerencia, setSugerencia] = useState<SugerenciaDTO | null>(null)
  const [error, setError] = useState('')

  async function consultar(e: FormEvent) {
    e.preventDefault()
    if (cargando || !sintomas.trim()) return
    setCargando(true)
    setError('')
    try {
      const resultado = await sugerirEspecialidad(sintomas.trim())
      setSugerencia(resultado)
      onSugerencia(resultado.especialidad)
    } catch (err) {
      setSugerencia(null)
      setError(mensajeDeErrorIA(err))
    } finally {
      setCargando(false)
    }
  }

  return (
    <section className="card ia-panel stack" aria-labelledby="ia-titulo">
      <h2 className="h2" id="ia-titulo">¿No sabés qué especialista necesitás?</h2>
      <form className="stack" style={{ gap: 12 }} onSubmit={consultar}>
        <div className="field">
          <label htmlFor="sintomas">CONTÁ TUS SÍNTOMAS</label>
          <textarea
            className="input"
            id="sintomas"
            rows={3}
            maxLength={MAX_SINTOMAS}
            aria-describedby="sintomas-contador"
            value={sintomas}
            onChange={(e) => setSintomas(e.target.value)}
          />
          <small className="muted" id="sintomas-contador">{sintomas.length}/{MAX_SINTOMAS}</small>
        </div>
        <button
          type="submit"
          className="btn btn-primary"
          style={{ alignSelf: 'flex-start' }}
          disabled={cargando || !sintomas.trim()}
        >
          {cargando ? 'Consultando…' : 'Sugerir especialidad'}
        </button>
      </form>
      <div aria-live="polite">
        {error && <p style={{ color: 'var(--accent)' }}>{error}</p>}
        {sugerencia && <ResultadoEspecialidad sugerencia={sugerencia} />}
      </div>
      <p className="muted" style={{ fontSize: 13 }}>
        Es una orientación automática y no reemplaza una consulta médica.
      </p>
    </section>
  )
}
