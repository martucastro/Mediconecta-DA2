import { test, expect } from '@playwright/test'
import { iniciarSesion, USUARIOS } from './helpers/sesion'

// Escenario 5 (SCRUM-388): el paciente cuenta sus síntomas y recibe una
// sugerencia de especialidad. Sin ANTHROPIC_API_KEY (docker-compose.yml la
// deja vacía por defecto) el gateway de IA responde con el clasificador de
// respaldo por palabras clave (ClasificadorPorPalabrasClave), determinista:
// "picazón"/"manchas"/"piel" siempre da DERMATOLOGIA, sin ningún signo de
// alarma, así que nunca es "urgente".
test('paciente recibe una sugerencia de especialidad por sus síntomas (modo respaldo)', async ({ page }) => {
  await iniciarSesion(page, USUARIOS.paciente.email, USUARIOS.paciente.password)
  await page.goto('./disponibilidad')

  await page.getByLabel('CONTÁ TUS SÍNTOMAS').fill('Tengo picazón y unas manchas en la piel desde hace unos días.')
  await page.getByRole('button', { name: 'Sugerir especialidad' }).click()

  await expect(page.getByRole('heading', { name: 'Te sugerimos: Dermatología' })).toBeVisible()
  await expect(page.getByText('El asistente no está disponible ahora, así que esta sugerencia es aproximada.')).toBeVisible()

  // La sugerencia filtra el select de profesionales a la especialidad elegida.
  await expect(page.getByText('Mostrando profesionales de Dermatología.')).toBeVisible()
})
