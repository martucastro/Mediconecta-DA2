import type { Page } from '@playwright/test'
import { expect } from '@playwright/test'
import { buscarEnTodasLasPaginas } from './paginado'
import type { Horario } from './horarios'

/** Abre un horario PRESENCIAL en la agenda del profesional ya logueado, en /agenda. */
export async function abrirHorario(page: Page, horario: Horario) {
  await page.goto('./agenda')
  await page.getByLabel('Ir a una fecha').fill(horario.fecha)
  await page.getByLabel('HORA').fill(horario.hora)

  // Esperar tambien el refetch que dispara abrirHorario() en AgendaPage.tsx
  // tras el POST (setRecarga -> GET /turnos/mios), no solo el click: la fila
  // nueva no esta en el DOM hasta que ese segundo pedido resuelve.
  await Promise.all([
    page.waitForResponse((r) => r.url().includes('/turnos/disponibilidad') && r.request().method() === 'POST'),
    page.waitForResponse((r) => r.url().includes('/turnos/mios') && r.request().method() === 'GET'),
    page.getByRole('button', { name: 'Abrir horario' }).click(),
  ])

  // La fila nueva aparece "LIBRE" y sin paciente: confirma que quedo abierta
  // antes de que otro escenario intente reservarla. Puede no estar en la
  // primera pagina si ya hay varios turnos ese dia (corridas anteriores).
  const fila = page.getByRole('listitem').filter({ hasText: horario.hora })
  await buscarEnTodasLasPaginas(page, fila)
  await expect(fila).toContainText('LIBRE')
  await expect(fila).toContainText('Sin paciente')
}
