import { test, expect } from '@playwright/test'
import { iniciarSesion, USUARIOS } from './helpers/sesion'

// Escenario 1 (SCRUM-388): login con cada rol y redireccion a su pantalla de
// inicio (rutaInicial en api.ts). Cada test usa su propio contexto de
// navegador (Playwright lo aisla por test): no hay sesion compartida entre
// roles ni con otros escenarios.

test('paciente inicia sesión y entra a Mis turnos', async ({ page }) => {
  await iniciarSesion(page, USUARIOS.paciente.email, USUARIOS.paciente.password)

  await expect(page).toHaveURL(/\/home$/)
  await expect(page).toHaveTitle(/Mis turnos · MediConecta/)
  await expect(page.getByRole('link', { name: 'Mis turnos', current: 'page' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Hola, Paciente' })).toBeVisible()
})

test('profesional inicia sesión y entra a Mi agenda', async ({ page }) => {
  await iniciarSesion(page, USUARIOS.profesional.email, USUARIOS.profesional.password)

  await expect(page).toHaveURL(/\/agenda$/)
  await expect(page).toHaveTitle(/Mi agenda · MediConecta/)
  await expect(page.getByRole('link', { name: 'Mi agenda', current: 'page' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Abrir horario' })).toBeVisible()
})

test('administrador inicia sesión y entra a Reclamos', async ({ page }) => {
  await iniciarSesion(page, USUARIOS.administrador.email, USUARIOS.administrador.password)

  await expect(page).toHaveURL(/\/admin$/)
  await expect(page).toHaveTitle(/Reclamos · MediConecta/)
  await expect(page.getByRole('link', { name: 'Reclamos', current: 'page' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Reclamos a obras sociales' })).toBeVisible()
})
