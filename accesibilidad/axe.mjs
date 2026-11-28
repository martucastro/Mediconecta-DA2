// axe-core completo (WCAG 2.0, 2.1 y 2.2, niveles A y AA, mas buenas
// practicas) sobre cada pantalla y sobre estados que solo aparecen despues de
// interactuar (SCRUM-154). Lighthouse corre un subconjunto de estas reglas y
// solo el estado inicial.
//
//   node axe.mjs <base> [ancho]
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import puppeteer from 'puppeteer-core'

const require = createRequire(import.meta.url)
const AXE = readFileSync(require.resolve('axe-core/axe.min.js'), 'utf8')
const [base = 'http://localhost:5174/mediconecta', ancho = '360'] = process.argv.slice(2)
const SESION = {
  PACIENTE: { id: 7, nombre: 'Sofía Gómez', email: 'paciente@mediconecta.com', rol: 'PACIENTE' },
  PROFESIONAL: { id: 2, nombre: 'Carla Benítez', email: 'profesional@mediconecta.com', rol: 'PROFESIONAL' },
  ADMINISTRADOR: { id: 1, nombre: 'Administración', email: 'admin@mediconecta.com', rol: 'ADMINISTRADOR' },
}
const dos = (n) => String(n).padStart(2, '0')
const ahora = () => { const d = new Date(); return `${d.getFullYear()}-${dos(d.getMonth() + 1)}-${dos(d.getDate())}T${dos(d.getHours())}:${dos(d.getMinutes())}:${dos(d.getSeconds())}` }
const HOLD = () => JSON.stringify({ id: 110, fechaHora: '2026-12-20T09:00:00', estado: 'EN_HOLD', modalidad: 'PRESENCIAL', consultorio: 'Consultorio 4B', profesionalId: 2, profesionalNombre: 'Dra. Carla Benítez', inicioHold: ahora(), coberturaAutorizada: true, coberturaPorcentaje: 70, copago: 6000, version: 1 })
const espera = (ms) => new Promise((r) => setTimeout(r, ms))

const ESTADOS = [
  ['login', '/', null],
  ['login con error', '/', null, async (p) => {
    await p.type('#email', 'nadie@mediconecta.com'); await p.type('#password', 'x')
    await p.click('button[type="submit"]'); await espera(600)
  }],
  ['mis turnos', '/home', 'PACIENTE'],
  ['disponibilidad', '/disponibilidad', 'PACIENTE'],
  ['disponibilidad con profesional y dia', '/disponibilidad', 'PACIENTE', async (p) => {
    const select = await p.$('select')
    if (select) { const valores = await p.$$eval('select option', (o) => o.map((x) => x.value).filter(Boolean)); if (valores[0]) await p.select('select', valores[0]) }
    await espera(500)
    const dia = await p.$('.day-btn'); if (dia) { await dia.click(); await espera(300) }
    const hora = await p.$('.slot, .slots button, [aria-pressed="false"]'); if (hora) { await hora.click(); await espera(300) }
  }],
  ['hold', '/hold', 'PACIENTE'],
  ['confirmacion', '/hold', 'PACIENTE', async (p) => { await p.click('.actions .btn-primary'); await espera(800) }],
  ['notificaciones', '/notificaciones', 'PACIENTE'],
  ['historia (paciente)', '/historia', 'PACIENTE'],
  ['agenda', '/agenda', 'PROFESIONAL'],
  ['agenda con error de alta', '/agenda', 'PROFESIONAL', async (p) => {
    const boton = await p.$('form button[type="submit"]'); if (boton) { await boton.click(); await espera(600) }
  }],
  ['historia (profesional)', '/historia?pacienteId=7', 'PROFESIONAL'],
  ['admin', '/admin', 'ADMINISTRADOR'],
  ['no encontrada', '/no-existe', null],
]

const navegador = await puppeteer.launch({ executablePath: process.env.CHROME_PATH ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless: true })
let total = 0
for (const [nombre, ruta, rol, accion] of ESTADOS) {
  const p = await navegador.newPage()
  await p.setViewport({ width: Number(ancho), height: 900, isMobile: Number(ancho) < 700 })
  await p.goto(`${base}/`, { waitUntil: 'domcontentloaded' })
  await p.evaluate((s, a, h) => {
    sessionStorage.clear()
    if (s) { sessionStorage.setItem('mediconecta_sesion', s); sessionStorage.setItem('mediconecta_auth', a) }
    if (h) sessionStorage.setItem('mediconecta_turno_en_hold', h)
  }, rol ? JSON.stringify(SESION[rol]) : null, rol ? 'Basic eDp5' : null, ruta === '/hold' ? HOLD() : null)
  await p.goto(`${base}${ruta}`, { waitUntil: 'networkidle0' })
  if (accion) await accion(p)
  await p.addScriptTag({ content: AXE })
  const violaciones = await p.evaluate(async () => {
    const r = await window.axe.run(document, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'] },
    })
    return r.violations.map((v) => ({ id: v.id, impacto: v.impact, nodos: v.nodes.slice(0, 3).map((n) => n.html.slice(0, 110)) }))
  })
  total += violaciones.length
  console.log(`${nombre.padEnd(38)} ${violaciones.length ? violaciones.map((v) => `${v.id} [${v.impacto}]`).join(', ') : 'sin violaciones'}`)
  for (const v of violaciones) for (const n of v.nodos) console.log(`      ${v.id}: ${n}`)
  await p.close()
}
console.log(`violaciones: ${total}`)
await navegador.close()
