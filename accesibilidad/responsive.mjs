// Responsive a 360, 768 y 1280 px (SCRUM-154): scroll horizontal y elementos
// interactivos cortados o fuera de la pantalla. Guarda capturas.
//
//   node responsive.mjs <base> <carpeta>
import { mkdirSync } from 'node:fs'
import puppeteer from 'puppeteer-core'

const [base = 'http://localhost:5174/mediconecta', salida = './capturas'] = process.argv.slice(2)
const SESION = {
  PACIENTE: { id: 7, nombre: 'Sofía Gómez', email: 'paciente@mediconecta.com', rol: 'PACIENTE' },
  PROFESIONAL: { id: 2, nombre: 'Carla Benítez', email: 'profesional@mediconecta.com', rol: 'PROFESIONAL' },
  ADMINISTRADOR: { id: 1, nombre: 'Administración', email: 'admin@mediconecta.com', rol: 'ADMINISTRADOR' },
}
const dos = (n) => String(n).padStart(2, '0')
const ahora = () => { const d = new Date(); return `${d.getFullYear()}-${dos(d.getMonth() + 1)}-${dos(d.getDate())}T${dos(d.getHours())}:${dos(d.getMinutes())}:${dos(d.getSeconds())}` }
const HOLD = () => JSON.stringify({ id: 110, fechaHora: '2026-12-20T09:00:00', estado: 'EN_HOLD', modalidad: 'PRESENCIAL', consultorio: 'Consultorio 4B', profesionalId: 2, profesionalNombre: 'Dra. Carla Benítez', inicioHold: ahora(), coberturaAutorizada: true, coberturaPorcentaje: 70, copago: 6000, version: 1 })
const PANTALLAS = [
  ['login', '/', null], ['mis-turnos', '/home', 'PACIENTE'], ['disponibilidad', '/disponibilidad', 'PACIENTE'],
  ['hold', '/hold', 'PACIENTE'], ['notificaciones', '/notificaciones', 'PACIENTE'], ['historia-paciente', '/historia', 'PACIENTE'],
  ['agenda', '/agenda', 'PROFESIONAL'], ['historia-profesional', '/historia?pacienteId=7', 'PROFESIONAL'], ['admin', '/admin', 'ADMINISTRADOR'],
]

mkdirSync(salida, { recursive: true })
const navegador = await puppeteer.launch({ executablePath: process.env.CHROME_PATH ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless: true })
let problemas = 0
for (const ancho of [360, 768, 1280]) {
  for (const [nombre, ruta, rol] of PANTALLAS) {
    const p = await navegador.newPage()
    await p.setViewport({ width: ancho, height: 900, isMobile: ancho < 700, deviceScaleFactor: 1 })
    await p.goto(`${base}/`, { waitUntil: 'domcontentloaded' })
    await p.evaluate((s, a, h) => {
      sessionStorage.clear()
      if (s) { sessionStorage.setItem('mediconecta_sesion', s); sessionStorage.setItem('mediconecta_auth', a) }
      if (h) sessionStorage.setItem('mediconecta_turno_en_hold', h)
    }, rol ? JSON.stringify(SESION[rol]) : null, rol ? 'Basic eDp5' : null, nombre === 'hold' ? HOLD() : null)
    await p.goto(`${base}${ruta}`, { waitUntil: 'networkidle0' })
    await new Promise((r) => setTimeout(r, 300))
    const r = await p.evaluate(() => {
      const ancho = window.innerWidth
      const extra = document.documentElement.scrollWidth - ancho
      // Interactivos visibles cuyo rectangulo se sale de la pantalla, o que un
      // ancestro con overflow recorta.
      const cortados = []
      for (const el of document.querySelectorAll('a, button, input, select, textarea, [tabindex]')) {
        const b = el.getBoundingClientRect()
        if (b.width === 0 || b.height === 0 || getComputedStyle(el).visibility === 'hidden') continue
        let recorte = b.right > ancho + 1 || b.left < -1
        for (let a = el.parentElement; a && !recorte; a = a.parentElement) {
          const cs = getComputedStyle(a)
          if (/(hidden|auto|scroll|clip)/.test(cs.overflowX)) {
            const ab = a.getBoundingClientRect()
            if (b.right > ab.right + 1 || b.left < ab.left - 1) recorte = true
          }
        }
        if (recorte) cortados.push((el.textContent || el.getAttribute('aria-label') || el.tagName).trim().slice(0, 30))
      }
      return { extra, cortados }
    })
    const mal = r.extra > 0 || r.cortados.length
    if (mal) problemas++
    console.log(`${String(ancho).padStart(4)}  ${nombre.padEnd(22)} ${r.extra > 0 ? `SCROLL ${r.extra}px  ` : ''}${r.cortados.length ? 'cortados: ' + r.cortados.join(' | ') : mal ? '' : 'ok'}`)
    await p.screenshot({ path: `${salida}/${nombre}-${ancho}.png`, fullPage: true })
    await p.close()
  }
}
console.log(`pantallas con problemas: ${problemas}`)
await navegador.close()
