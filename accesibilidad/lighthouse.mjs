// Lighthouse (accesibilidad) sobre las pantallas de MediConecta, en mobile y
// desktop, con user flows: la sesion vive en sessionStorage, que es por
// pestaña, asi que se carga en la misma pestaña antes de navegar.
//
//   node lighthouse.mjs <base> <carpeta-de-informes> [filtro]
import { mkdirSync, writeFileSync } from 'node:fs'
import puppeteer from 'puppeteer-core'
import { startFlow, desktopConfig } from 'lighthouse'

const [base = 'http://localhost:5174/mediconecta', salida = './informes', filtro = ''] = process.argv.slice(2)
// Ruta de Chrome: CHROME_PATH, o la de Windows por defecto.
const CHROME = process.env.CHROME_PATH ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe'

const SESION = {
  PACIENTE: { id: 7, nombre: 'Sofía Gómez', email: 'paciente@mediconecta.com', rol: 'PACIENTE' },
  PROFESIONAL: { id: 2, nombre: 'Carla Benítez', email: 'profesional@mediconecta.com', rol: 'PROFESIONAL' },
  ADMINISTRADOR: { id: 1, nombre: 'Administración', email: 'admin@mediconecta.com', rol: 'ADMINISTRADOR' },
}
const dos = (n) => String(n).padStart(2, '0')
const ahora = () => { const d = new Date(); return `${d.getFullYear()}-${dos(d.getMonth() + 1)}-${dos(d.getDate())}T${dos(d.getHours())}:${dos(d.getMinutes())}:${dos(d.getSeconds())}` }
const HOLD = () => JSON.stringify({ id: 110, fechaHora: '2026-12-20T09:00:00', estado: 'EN_HOLD', modalidad: 'PRESENCIAL', consultorio: 'Consultorio 4B', profesionalId: 2, profesionalNombre: 'Dra. Carla Benítez', inicioHold: ahora(), coberturaAutorizada: true, coberturaPorcentaje: 70, copago: 6000, version: 1 })

const PANTALLAS = [
  { nombre: 'login', ruta: '/' },
  { nombre: 'mis-turnos', ruta: '/home', rol: 'PACIENTE' },
  { nombre: 'disponibilidad', ruta: '/disponibilidad', rol: 'PACIENTE' },
  { nombre: 'hold', ruta: '/hold', rol: 'PACIENTE', hold: true },
  { nombre: 'confirmacion', ruta: '/hold', rol: 'PACIENTE', hold: true, snapshot: async (p) => {
    await p.click('.actions .btn-primary')
    await new Promise((r) => setTimeout(r, 800))
  } },
  { nombre: 'notificaciones', ruta: '/notificaciones', rol: 'PACIENTE' },
  { nombre: 'historia-paciente', ruta: '/historia', rol: 'PACIENTE' },
  { nombre: 'agenda', ruta: '/agenda', rol: 'PROFESIONAL' },
  { nombre: 'historia-profesional', ruta: '/historia?pacienteId=7', rol: 'PROFESIONAL' },
  { nombre: 'admin', ruta: '/admin', rol: 'ADMINISTRADOR' },
]

mkdirSync(salida, { recursive: true })
const navegador = await puppeteer.launch({ executablePath: CHROME, headless: true, args: ['--lang=es-AR'] })
const resultados = []
for (const factor of ['mobile', 'desktop']) {
  for (const pantalla of PANTALLAS.filter((p) => p.nombre.includes(filtro))) {
    const pagina = await navegador.newPage()
    await pagina.goto(`${base}/`, { waitUntil: 'domcontentloaded' })
    await pagina.evaluate((sesion, auth, hold) => {
      sessionStorage.clear()
      if (sesion) {
        sessionStorage.setItem('mediconecta_sesion', sesion)
        sessionStorage.setItem('mediconecta_auth', auth)
      }
      if (hold) sessionStorage.setItem('mediconecta_turno_en_hold', hold)
    }, pantalla.rol ? JSON.stringify(SESION[pantalla.rol]) : null,
       pantalla.rol ? 'Basic ' + Buffer.from(`${SESION[pantalla.rol].email}:x`).toString('base64') : null,
       pantalla.hold ? HOLD() : null)

    const config = factor === 'desktop'
      ? { ...desktopConfig, settings: { ...desktopConfig.settings, onlyCategories: ['accessibility'], disableStorageReset: true } }
      : { extends: 'lighthouse:default', settings: { onlyCategories: ['accessibility'], disableStorageReset: true } }
    const flow = await startFlow(pagina, { config })
    if (pantalla.snapshot) {
      await pagina.goto(`${base}${pantalla.ruta}`, { waitUntil: 'networkidle0' })
      if (factor === 'desktop') await pagina.setViewport({ width: 1350, height: 940 })
      await pantalla.snapshot(pagina)
      await flow.snapshot({ name: pantalla.nombre })
    } else {
      await flow.navigate(`${base}${pantalla.ruta}`, { name: pantalla.nombre })
    }
    const flujo = await flow.createFlowResult()
    const lhr = flujo.steps.at(-1).lhr
    const puntaje = Math.round((lhr.categories.accessibility.score ?? 0) * 100)
    const fallas = Object.values(lhr.audits)
      .filter((a) => a.scoreDisplayMode === 'binary' && a.score === 0)
      .map((a) => ({ id: a.id, titulo: a.title, elementos: (a.details?.items ?? []).slice(0, 4).map((i) => i.node?.snippet ?? i.node?.selector ?? '') }))
    resultados.push({ pantalla: pantalla.nombre, factor, puntaje, fallas })
    writeFileSync(`${salida}/${pantalla.nombre}-${factor}.html`, await flow.generateReport())
    console.log(`${String(puntaje).padStart(3)}  ${factor.padEnd(7)} ${pantalla.nombre}${fallas.length ? '  ->  ' + fallas.map((f) => f.id).join(', ') : ''}`)
    await pagina.close()
  }
}
writeFileSync(`${salida}/resumen.json`, JSON.stringify(resultados, null, 2))
await navegador.close()
