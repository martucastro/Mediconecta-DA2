import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'
import {
  etiquetaEspecialidad,
  filtrarPorEspecialidad,
  mensajeDeErrorIA,
  sugerirEspecialidad,
  textoProfesional,
  type SugerenciaDTO,
} from './especialidad'
import PanelEspecialidad, { ResultadoEspecialidad } from './pages/PanelEspecialidad'

const PROFESIONALES = [
  { id: 1, nombre: 'Dra. Pérez', especialidad: 'CARDIOLOGIA' as const },
  { id: 2, nombre: 'Dr. Gómez', especialidad: null },
  { id: 3, nombre: 'Dra. Ruiz' }, // JSON-B omite el campo null
  { id: 4, nombre: 'Dr. Sosa', especialidad: 'OTORRINOLARINGOLOGIA' as const },
]

function sugerencia(extra: Partial<SugerenciaDTO> = {}): SugerenciaDTO {
  return { especialidad: 'CARDIOLOGIA', urgente: false, explicacion: 'Por el dolor en el pecho.', fuente: 'IA', ...extra }
}

function respuesta(status: number, cuerpo: unknown) {
  return new Response(JSON.stringify(cuerpo), { status, headers: { 'Content-Type': 'application/json' } })
}

describe('etiquetaEspecialidad', () => {
  it('traduce el valor del backend a un nombre legible', () => {
    expect(etiquetaEspecialidad('CLINICA_MEDICA')).toBe('Clínica médica')
    expect(etiquetaEspecialidad('OTORRINOLARINGOLOGIA')).toBe('Otorrinolaringología')
  })

  it('sin especialidad (null, ausente o desconocida) no muestra nada', () => {
    expect(etiquetaEspecialidad(null)).toBe('')
    expect(etiquetaEspecialidad(undefined)).toBe('')
    expect(etiquetaEspecialidad('ASTROLOGIA')).toBe('')
  })
})

describe('textoProfesional', () => {
  it('muestra la especialidad junto al nombre, o solo el nombre si no tiene', () => {
    expect(textoProfesional(PROFESIONALES[0])).toBe('Dra. Pérez · Cardiología')
    expect(textoProfesional(PROFESIONALES[1])).toBe('Dr. Gómez')
    expect(textoProfesional(PROFESIONALES[2])).toBe('Dra. Ruiz')
  })
})

describe('filtrarPorEspecialidad', () => {
  it('deja solo los profesionales de la especialidad sugerida', () => {
    expect(filtrarPorEspecialidad(PROFESIONALES, 'CARDIOLOGIA').map((p) => p.id)).toEqual([1])
  })

  it('sin sugerencia ("Ver todos") la lista queda igual que antes', () => {
    expect(filtrarPorEspecialidad(PROFESIONALES, null)).toBe(PROFESIONALES)
  })
})

describe('sugerirEspecialidad', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    // api() reads the session from sessionStorage, which Node only provides from v25 (CI runs Node 22).
    const datos = new Map<string, string>()
    vi.stubGlobal('sessionStorage', {
      getItem: (clave: string) => datos.get(clave) ?? null,
      setItem: (clave: string, valor: string) => void datos.set(clave, valor),
      removeItem: (clave: string) => void datos.delete(clave),
    })
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    fetchMock.mockReset()
  })

  it('manda los sintomas por POST al gateway de IA y devuelve la sugerencia', async () => {
    fetchMock.mockResolvedValue(respuesta(200, sugerencia()))

    await expect(sugerirEspecialidad('me duele el pecho')).resolves.toEqual(sugerencia())

    const [url, opciones] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toMatch(/\/api\/ia\/especialidad$/)
    expect(opciones.method).toBe('POST')
    expect(JSON.parse(opciones.body as string)).toEqual({ sintomas: 'me duele el pecho' })
  })

  it('un 400 muestra el "detail" del Problem Details', async () => {
    fetchMock.mockResolvedValue(respuesta(400, { title: 'Bad Request', status: 400, detail: 'Contá tus síntomas.' }))

    const err = await sugerirEspecialidad('').catch((e: unknown) => e)

    expect(mensajeDeErrorIA(err)).toBe('Contá tus síntomas.')
  })

  it('un 429 pide esperar unos minutos', async () => {
    fetchMock.mockResolvedValue(respuesta(429, { title: 'Too Many Requests', status: 429, detail: 'rate limited' }))

    const err = await sugerirEspecialidad('tos').catch((e: unknown) => e)

    expect(mensajeDeErrorIA(err)).toBe('Hiciste muchas consultas seguidas, probá en unos minutos.')
  })

  it('un 500 o un error de red da un mensaje generico, sin mostrar lo que diga el servidor', async () => {
    fetchMock.mockResolvedValueOnce(new Response('<html>stack trace</html>', { status: 500 }))
    const err500 = await sugerirEspecialidad('tos').catch((e: unknown) => e)
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'))
    const errRed = await sugerirEspecialidad('tos').catch((e: unknown) => e)

    expect(mensajeDeErrorIA(err500)).not.toContain('stack')
    expect(mensajeDeErrorIA(err500)).toMatch(/Probá de nuevo/)
    expect(mensajeDeErrorIA(errRed)).toMatch(/No se pudo conectar/)
  })
})

describe('PanelEspecialidad', () => {
  it('muestra el panel con un textarea con label, limite de 1000 y contador', () => {
    const html = renderToStaticMarkup(<PanelEspecialidad onSugerencia={() => {}} />)

    expect(html).toContain('¿No sabés qué especialista necesitás?')
    expect(html).toMatch(/<label[^>]*for="sintomas"/)
    expect(html).toMatch(/<textarea[^>]*id="sintomas"[^>]*maxLength="1000"/)
    expect(html).toContain('0/1000')
    expect(html).toContain('aria-live="polite"')
    expect(html).toContain('no reemplaza una consulta médica')
  })
})

describe('ResultadoEspecialidad', () => {
  it('muestra la especialidad legible y la explicacion', () => {
    const html = renderToStaticMarkup(<ResultadoEspecialidad sugerencia={sugerencia()} />)

    expect(html).toContain('Cardiología')
    expect(html).toContain('Por el dolor en el pecho.')
    expect(html).not.toContain('role="alert"')
    expect(html).not.toContain('aproximada')
  })

  it('si es urgente, alerta que no espere un turno y vaya a una guardia o llame al 107', () => {
    const html = renderToStaticMarkup(<ResultadoEspecialidad sugerencia={sugerencia({ urgente: true })} />)

    expect(html).toMatch(/role="alert"[^>]*>[^]*guardia[^]*107/)
    expect(html).toContain('Cardiología')
  })

  it('si viene del respaldo, avisa que la sugerencia es aproximada', () => {
    const html = renderToStaticMarkup(<ResultadoEspecialidad sugerencia={sugerencia({ fuente: 'RESPALDO' })} />)

    expect(html).toContain('aproximada')
  })

  it('una explicacion con HTML se muestra como texto, nunca como markup', () => {
    const html = renderToStaticMarkup(
      <ResultadoEspecialidad sugerencia={sugerencia({ explicacion: '<img src=x onerror=alert(1)>' })} />,
    )

    expect(html).not.toContain('<img src=x')
    expect(html).toContain('&lt;img src=x onerror=alert(1)&gt;')
  })
})
