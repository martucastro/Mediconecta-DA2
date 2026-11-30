// Genera un PDF A4 a partir de un Markdown del repo (por defecto, el documento final).
// Uso: node generar.mjs [entrada.md] [salida.pdf]
// Lo corre docs/pdf/generar.sh dentro de Docker; ver ese script.
import { readFile, writeFile } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { marked } from 'marked'
import puppeteer from 'puppeteer-core'

const aqui = dirname(fileURLToPath(import.meta.url))
const entrada = resolve(process.argv[2] ?? resolve(aqui, '../documento-final.md'))
const salida = resolve(process.argv[3] ?? resolve(aqui, '../documento-final.pdf'))
const chrome = process.env.CHROME_PATH ?? '/usr/bin/chromium'

// Los bloques ```mermaid quedan como <pre class="mermaid"> para que los dibuje mermaid.js;
// el resto del código se escapa como texto.
const renderer = new marked.Renderer()
const codigoPorDefecto = renderer.code.bind(renderer)
// El texto va escapado: mermaid lo lee del innerHTML y decodifica las entidades, y sin
// escapar el navegador tomaría los <br/> de las etiquetas como HTML.
const escapar = (texto) => texto.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
renderer.code = (token) => (token.lang === 'mermaid'
  ? `<pre class="mermaid">${escapar(token.text)}</pre>`
  : codigoPorDefecto(token))

const markdown = await readFile(entrada, 'utf8')
const cuerpo = marked.parse(markdown, { renderer, gfm: true })
const titulo = (markdown.match(/^#\s+(.+)$/m)?.[1] ?? 'MediConecta').trim()
const estilo = await readFile(resolve(aqui, 'estilo.css'), 'utf8')

const html = `<!doctype html>
<html lang="es"><head><meta charset="utf-8"><title>${titulo}</title>
<base href="${pathToFileURL(dirname(entrada) + '/').href}">
<style>${estilo}</style></head>
<body>${cuerpo}</body></html>`

const navegador = await puppeteer.launch({
  executablePath: chrome,
  args: ['--no-sandbox', '--disable-dev-shm-usage', '--allow-file-access-from-files'],
})
try {
  const pagina = await navegador.newPage()
  await pagina.setContent(html, { waitUntil: 'load' })
  await pagina.addScriptTag({ path: resolve(aqui, 'node_modules/mermaid/dist/mermaid.min.js') })
  // Dibuja todos los diagramas y espera a que terminen antes de imprimir.
  const errorDeMermaid = await pagina.evaluate(async () => {
    window.mermaid.initialize({ startOnLoad: false, theme: 'neutral', securityLevel: 'strict' })
    try {
      await window.mermaid.run({ querySelector: 'pre.mermaid' })
      return null
    } catch (e) {
      return String(e?.message ?? e?.str ?? JSON.stringify(e))
    }
  })
  if (errorDeMermaid) throw new Error(`Mermaid: ${errorDeMermaid}`)
  const fallidos = await pagina.$$eval('pre.mermaid', (nodos) => nodos.filter((n) => !n.querySelector('svg')).length)
  if (fallidos > 0) throw new Error(`${fallidos} diagrama(s) Mermaid no se pudieron dibujar`)
  const pdf = await pagina.pdf({
    format: 'A4',
    printBackground: true,
    margin: { top: '18mm', bottom: '18mm', left: '16mm', right: '16mm' },
    displayHeaderFooter: true,
    headerTemplate: '<span></span>',
    footerTemplate: `<div style="font-size:8px;color:#666;width:100%;text-align:center;">
      ${titulo.replace(/[<>&]/g, '')} · <span class="pageNumber"></span> / <span class="totalPages"></span></div>`,
  })
  await writeFile(salida, pdf)
  console.log(`PDF generado: ${salida}`)
} finally {
  await navegador.close()
}
