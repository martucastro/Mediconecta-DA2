import { describe, expect, it } from 'vitest'
import { decidirAcceso, mensajeDelBackend, rutaInicial, type Sesion } from './api'

const ADMIN: Sesion = { id: 1, nombre: 'Admin', email: 'admin@ejemplo.com', rol: 'ADMINISTRADOR' }

describe('rutaInicial', () => {
  it('lleva a cada rol a su pantalla, el administrador incluido', () => {
    expect(rutaInicial('PACIENTE')).toBe('/home')
    expect(rutaInicial('PROFESIONAL')).toBe('/agenda')
    expect(rutaInicial('ADMINISTRADOR')).toBe('/admin')
  })
})

describe('decidirAcceso', () => {
  it('manda al administrador a su panel si pide una pantalla de otro rol', () => {
    expect(decidirAcceso(ADMIN, ['PACIENTE'])).toBe('/admin')
  })

  it('deja pasar al administrador a su panel', () => {
    expect(decidirAcceso(ADMIN, ['ADMINISTRADOR'])).toBeNull()
  })
})

describe('mensajeDelBackend', () => {
  it('lee "detail" en un error Problem Details (SCRUM-137)', () => {
    const cuerpo = JSON.stringify({
      type: 'about:blank',
      title: 'Forbidden',
      status: 403,
      detail: 'No tiene permisos para realizar esta operación.',
      error: 'No tiene permisos para realizar esta operación.',
    })

    expect(mensajeDelBackend(cuerpo)).toBe('No tiene permisos para realizar esta operación.')
  })

  it('cae a "error" si no hay "detail" (formato viejo, SCRUM-132)', () => {
    expect(mensajeDelBackend(JSON.stringify({ error: 'Usuario no encontrado.' }))).toBe('Usuario no encontrado.')
  })

  it('un texto plano (por ejemplo el login) se devuelve tal cual', () => {
    expect(mensajeDelBackend('Credenciales inválidas')).toBe('Credenciales inválidas')
  })

  it('una pagina HTML de error no se muestra cruda', () => {
    expect(mensajeDelBackend('<html><body>500</body></html>')).toBe('')
  })

  it('un cuerpo vacio no tiene mensaje', () => {
    expect(mensajeDelBackend('   ')).toBe('')
  })
})
