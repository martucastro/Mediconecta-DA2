import { test } from '@playwright/test'
import { abrirHorario } from './helpers/agenda'
import { horarioDeManana } from './helpers/horarios'
import { iniciarSesion, USUARIOS } from './helpers/sesion'

// Escenario 4 (SCRUM-388): el profesional abre una franja horaria y la ve en
// su propia agenda. Mismo profesional que el escenario de reservar+confirmar
// pero a una hora bien distinta (20 minutos de diferencia), para no abrir
// dos veces el mismo horario en la misma corrida.
const horario = horarioDeManana(20)

test('profesional abre un horario y lo ve LIBRE en su agenda', async ({ page }) => {
  await iniciarSesion(page, USUARIOS.profesional.email, USUARIOS.profesional.password)
  // abrirHorario ya deja la aserción de que la fila nueva aparece LIBRE y
  // sin paciente, en la misma pantalla /agenda del profesional.
  await abrirHorario(page, horario)
})
