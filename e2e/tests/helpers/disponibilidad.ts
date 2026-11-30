import type { Page } from '@playwright/test'
import { buscarEnTodasLasPaginas } from './paginado'
import type { Horario } from './horarios'

/**
 * Elige un profesional (por su nombre, como lo ofrece el <select>) y reserva
 * el horario indicado desde /disponibilidad. Deja al paciente en /hold.
 */
export async function reservarTurno(page: Page, nombreProfesional: string, horario: Horario) {
  await page.goto('./disponibilidad')
  await page.getByLabel('PROFESIONAL').selectOption({ label: nombreProfesional })

  // Si ya hay otros dias con disponibilidad para este profesional (de una
  // corrida anterior sobre el mismo volumen), hay que pararse en el dia de
  // "mañana" antes de buscar el horario.
  const diaBoton = page.getByRole('button', { name: new RegExp(`\\b${horario.diaDelMes}\\b`) })
  if (await diaBoton.count() > 0) {
    await diaBoton.first().click()
  }

  // El horario puede no estar en la primera pagina de la grilla (se acumulan
  // turnos de corridas anteriores sobre el mismo volumen de Docker).
  const slot = page.getByRole('button', { name: new RegExp(`^${horario.hora}`) })
  await buscarEnTodasLasPaginas(page, slot)
  await slot.click()
  await page.getByRole('button', { name: new RegExp(`^Reservar ${horario.hora}`) }).click()
}
