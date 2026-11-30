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
    // El backend corre siempre en America/Argentina/Buenos_Aires
    // (JAVA_TOOL_OPTIONS en docker-compose.yml) y manda fechas sin zona
    // horaria (LocalDateTime, ver el comentario de fechas.ts): el frontend
    // asume que el navegador esta en esa misma zona para interpretarlas. En
    // un runner de CI en UTC (GitHub Actions), un hold recien creado se leia
    // como si ya hubiera vencido 3 horas antes (ver docs mas abajo). No es
    // un bug de la app: es un supuesto de entorno ya documentado en
    // fechas.ts ("servidor y navegador estan en la misma zona en el entorno
    // del TP"); el navegador de las pruebas tiene que cumplirlo igual que
    // cualquier maquina real desplegada con este mismo docker-compose.yml.
    timezoneId: 'America/Argentina/Buenos_Aires',
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
})
