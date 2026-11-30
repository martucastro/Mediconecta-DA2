import { expect, type Locator, type Page } from '@playwright/test'

/**
 * Pasa de página (botón "Página siguiente", Paginador.tsx) mientras el
 * elemento buscado no aparezca y queden páginas. Los turnos y horarios de
 * las pruebas se acumulan entre corridas (sin "docker compose down -v" en el
 * medio: ver e2e/README.md) y la lista pagina de a 5: lo que se acaba de
 * crear puede no estar en la primera página.
 *
 * Espera a que el indicador "Página X de Y" cambie de texto despues de cada
 * click, no solo a que el evento del click se dispare: el cambio de página
 * es un setState de React, y un count() inmediato despues del click puede
 * seguir leyendo el DOM de la página anterior.
 */
export async function buscarEnTodasLasPaginas(page: Page, buscado: Locator, maximoDePaginas = 30) {
  const indicador = page.getByText(/^Página \d+ de \d+$/)
  const siguiente = page.getByRole('button', { name: 'Página siguiente' })

  for (let i = 0; i < maximoDePaginas; i++) {
    // Espera corta (no un count() instantaneo) en la pagina actual: justo
    // despues de crear el dato puede haber un fetch de refresco en curso, y
    // el elemento tarda un instante en aparecer sin estar en otra pagina.
    const aparecioAca = await buscado
      .first()
      .waitFor({ state: 'attached', timeout: 2000 })
      .then(() => true)
      .catch(() => false)
    if (aparecioAca) return

    if ((await siguiente.count()) === 0 || !(await siguiente.isEnabled())) return

    const textoAnterior = await indicador.textContent()
    await siguiente.click()
    await expect(indicador).not.toHaveText(textoAnterior ?? '')
  }
}
