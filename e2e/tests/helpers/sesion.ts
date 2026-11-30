import type { APIRequestContext, Page } from '@playwright/test'

// Usuarios del seed (SeedDeUsuariosIniciales): existen siempre que la base
// arranque vacia. Las contrasenas salen de las mismas variables de entorno
// que usa docker-compose.yml y deploy/smoke-test.sh, con el mismo default.
export const USUARIOS = {
  administrador: {
    email: 'admin@mediconecta.com',
    password: process.env.MEDICONECTA_ADMIN_PASSWORD ?? 'cambiar123',
  },
  profesional: {
    email: 'profesional@mediconecta.com',
    password: process.env.MEDICONECTA_PROFESIONAL_PASSWORD ?? 'cambiar123',
  },
  // Segundo profesional del seed (especialidad distinta): se usa en el
  // escenario de cancelar un turno para no compartir agenda con el
  // escenario de reservar+confirmar y evitar cualquier choque entre los dos.
  cardiologa: {
    email: 'cardiologa@mediconecta.com',
    password: process.env.MEDICONECTA_PROFESIONAL_PASSWORD ?? 'cambiar123',
  },
  paciente: {
    email: 'paciente@mediconecta.com',
    password: process.env.MEDICONECTA_PACIENTE_PASSWORD ?? 'cambiar123',
  },
} as const

/** Inicia sesion desde el login (ruta "/") llenando el formulario como un usuario real. */
export async function iniciarSesion(page: Page, email: string, password: string) {
  // Ruta relativa, sin "/" inicial: con baseURL="http://host/mediconecta/",
  // un goto('/') resuelve contra el ORIGEN (pisa el path "/mediconecta/"),
  // no contra la base. goto('./') si respeta el path de baseURL.
  await page.goto('./')
  await page.getByLabel('CORREO').fill(email)
  await page.getByLabel('CONTRASEÑA').fill(password)
  await page.getByRole('button', { name: 'Ingresar' }).click()

  // El login es async (POST /usuarios/login y despues navigate()): hay que
  // esperar la redireccion antes de seguir, o un page.goto() inmediato
  // despues de este helper puede cortar el fetch a mitad de camino y la
  // sesion nunca llega a guardarse en sessionStorage.
  await page.waitForURL(/\/(home|agenda|admin)$/)
}

/**
 * Registra un paciente descartable, con contraseña propia, para escenarios
 * que no pueden compartir a paciente@mediconecta.com con otro escenario: un
 * paciente solo puede tener UN turno reservado sin confirmar a la vez
 * ("Ya tenés otro turno reservado sin confirmar"), así que dos escenarios
 * reservando en paralelo con el mismo paciente pueden chocar entre sí. El
 * registro público (POST /usuarios) no tiene pantalla propia en la SPA: es
 * una llamada de armado de datos, no parte del escenario que se prueba.
 */
export async function registrarPacienteDescartable(request: APIRequestContext, prefijo: string) {
  const email = `e2e-${prefijo}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@mediconecta.test`
  const password = 'e2e-Prueba123'
  const respuesta = await request.post('api/usuarios', {
    data: { nombre: `Paciente E2E ${prefijo}`, email, rol: 'PACIENTE', contrasena: password },
  })
  if (!respuesta.ok()) {
    throw new Error(`No se pudo registrar el paciente descartable (${respuesta.status()})`)
  }
  return { email, password }
}
