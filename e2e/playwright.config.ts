import { defineConfig, devices } from '@playwright/test'

// Contra la app real levantada con docker compose (SCRUM-388): el mismo WAR
// sirve el frontend y la API bajo /mediconecta/, no hay dev server de Vite
// de por medio. BASE_URL permite apuntar a otro host/puerto sin tocar este
// archivo (por ejemplo, un WildFly manual en otro puerto).
const BASE_URL = process.env.BASE_URL ?? 'http://localhost:8080/mediconecta/'

export default defineConfig({
  testDir: './tests',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  // Un reintento en CI: a veces el primer pedido tras levantar el stack tarda
  // un poco mas de lo esperado (JIT, pools de conexion recien creados). En
  // local, sin reintentos: un fallo tiene que verse a la primera.
  retries: process.env.CI ? 1 : 0,
  reporter: [
    ['list'],
    ['html', { outputFolder: 'playwright-report', open: 'never' }],
  ],
  // 7 escenarios corriendo en paralelo contra un solo contenedor local
  // pueden tardar mas de los 5 s por defecto bajo carga (varios reservan y
  // confirman turnos al mismo tiempo): 10 s da margen sin esconder un fallo real.
  expect: { timeout: 10_000 },
  use: {
    baseURL: BASE_URL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
})
