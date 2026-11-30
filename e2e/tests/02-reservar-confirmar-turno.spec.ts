import { test, expect } from '@playwright/test'
import { abrirHorario } from './helpers/agenda'
import { reservarTurno } from './helpers/disponibilidad'
import { horarioDeManana } from './helpers/horarios'
import { buscarEnTodasLasPaginas } from './helpers/paginado'
import { iniciarSesion, USUARIOS } from './helpers/sesion'

// Escenario 2 (SCRUM-388): el paciente reserva un turno, lo confirma con
// copago y lo ve en "Mis turnos". El profesional usado (profesional@...) es
// propio de este escenario; el horario que abre es "mañana" a una hora que
// depende del momento de la corrida, para no chocar con otra corrida sobre
// el mismo volumen de Docker. paciente@mediconecta.com ya esta afiliado a
// una obra social por SeedDeAfiliaciones (plan medio, 70 %): la reserva
// siempre deja un copago a confirmar, sin pasos manuales previos.
const NOMBRE_PROFESIONAL = 'Profesional de prueba · Clínica médica'
const horario = horarioDeManana(0)

test('paciente reserva, confirma con copago y lo ve en Mis turnos', async ({ page, browser }) => {
  // El profesional abre el horario en un contexto propio, para no mezclar su
  // sesion con la del paciente en la misma pagina.
  const contextoProfesional = await browser.newContext()
  const paginaProfesional = await contextoProfesional.newPage()
  await iniciarSesion(paginaProfesional, USUARIOS.profesional.email, USUARIOS.profesional.password)
  await abrirHorario(paginaProfesional, horario)
  await contextoProfesional.close()

  await iniciarSesion(page, USUARIOS.paciente.email, USUARIOS.paciente.password)
  await reservarTurno(page, NOMBRE_PROFESIONAL, horario)

  // /hold: queda reservado, con un copago mayor a $0 (cobertura autorizada).
  await expect(page).toHaveURL(/\/hold$/)
  await expect(page.getByText('TU TURNO ESTÁ RESERVADO')).toBeVisible()
  await expect(page.getByText('Autorizada ·')).toBeVisible()
  // PESOS.format() en HoldPage.tsx: un monto en pesos argentinos visible es
  // el copago; si fuera $0 o sin cobertura se mostraria "—" en su lugar.
  await expect(page.getByText(/\$\s?[\d.,]+/)).toBeVisible()

  // Medio de pago que siempre aprueba (ver MEDIOS_DE_PAGO en HoldPage.tsx).
  await page.getByLabel('MEDIO DE PAGO').selectOption({ label: 'Tarjeta de prueba (se aprueba)' })
  await page.getByRole('button', { name: 'Confirmar turno' }).click()

  await expect(page.getByText('TURNO CONFIRMADO')).toBeVisible()
  await page.getByRole('link', { name: 'Volver al inicio' }).click()

  // /home: el turno confirmado aparece en "Mis turnos", con su cobertura.
  // "Mis turnos" tambien pagina de a 5: puede no estar en la primera pagina
  // si ya hay varios turnos confirmados con este profesional (otras corridas).
  await expect(page).toHaveURL(/\/home$/)
  const tarjeta = page.getByRole('article')
    .filter({ hasText: 'Profesional de prueba' })
    .filter({ hasText: horario.hora })
  await buscarEnTodasLasPaginas(page, tarjeta)
  await expect(tarjeta).toContainText('Cobertura autorizada')
})
