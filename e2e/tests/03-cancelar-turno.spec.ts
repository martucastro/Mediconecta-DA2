import { test, expect } from '@playwright/test'
import { abrirHorario } from './helpers/agenda'
import { reservarTurno } from './helpers/disponibilidad'
import { horarioDeManana } from './helpers/horarios'
import { buscarEnTodasLasPaginas } from './helpers/paginado'
import { iniciarSesion, registrarPacienteDescartable, USUARIOS } from './helpers/sesion'

// Escenario 3 (SCRUM-388): el paciente cancela un turno. Usa a la cardióloga
// de prueba (otro profesional del seed, con su propia agenda) para que este
// escenario nunca comparta turno con el de reservar+confirmar, sin depender
// de que los horarios no coincidan. Y usa un paciente descartable propio, no
// paciente@mediconecta.com: un paciente solo puede tener un turno reservado
// sin confirmar a la vez, así que compartirlo con el escenario de
// reservar+confirmar (que también reserva) podía chocar si los dos corrían
// en paralelo.
//
// La unica cancelacion disponible desde la SPA hoy es "Liberar el turno" en
// /hold, mientras el turno sigue EN_HOLD (ver ServicioDeTurnos: EN_HOLD ->
// DISPONIBLE). No hay un botón para cancelar un turno ya CONFIRMADO en
// ninguna pantalla del frontend.
const NOMBRE_PROFESIONAL = 'Cardióloga de prueba · Cardiología'
const horario = horarioDeManana(10)

test('paciente reserva y cancela el turno, que vuelve a quedar disponible', async ({ page, browser, request }) => {
  const contextoProfesional = await browser.newContext()
  const paginaProfesional = await contextoProfesional.newPage()
  await iniciarSesion(paginaProfesional, USUARIOS.cardiologa.email, USUARIOS.cardiologa.password)
  await abrirHorario(paginaProfesional, horario)
  await contextoProfesional.close()

  const paciente = await registrarPacienteDescartable(request, 'cancelar')
  await iniciarSesion(page, paciente.email, paciente.password)
  await reservarTurno(page, NOMBRE_PROFESIONAL, horario)

  await expect(page).toHaveURL(/\/hold$/)
  await expect(page.getByText('TU TURNO ESTÁ RESERVADO')).toBeVisible()

  await page.getByRole('button', { name: 'Liberar el turno' }).click()

  // Vuelve a "Reservar un turno" con el mismo profesional preseleccionado
  // (ver HoldPage.tsx: navigate con state.profesionalId).
  await expect(page).toHaveURL(/\/disponibilidad$/)

  // El turno liberado vuelve a aparecer como disponible: si siguiera
  // reservado, este horario ya no estaría en la grilla (GET /turnos solo
  // devuelve turnos DISPONIBLE).
  const diaBoton = page.getByRole('button', { name: new RegExp(`\\b${horario.diaDelMes}\\b`) })
  if (await diaBoton.count() > 0) {
    await diaBoton.first().click()
  }
  const slot = page.getByRole('button', { name: new RegExp(`^${horario.hora}`) })
  await buscarEnTodasLasPaginas(page, slot)
  await expect(slot).toBeVisible()
})
