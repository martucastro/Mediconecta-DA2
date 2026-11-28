import { describe, expect, it } from 'vitest'
import { ClavesDeIdempotencia, encabezadoIfMatch } from './concurrencia'

function generadorDePrueba() {
  let n = 0
  return () => `clave-${++n}`
}

describe('ClavesDeIdempotencia', () => {
  it('reusa la clave de una operacion en cada reintento', () => {
    const claves = new ClavesDeIdempotencia(generadorDePrueba())

    expect(claves.para('reservar:5')).toBe('clave-1')
    expect(claves.para('reservar:5')).toBe('clave-1')
  })

  it('da claves distintas a operaciones distintas', () => {
    const claves = new ClavesDeIdempotencia(generadorDePrueba())

    expect(claves.para('confirmar:5:tok_visa')).toBe('clave-1')
    // Otro medio de pago es otro cuerpo: con la misma clave seria 422.
    expect(claves.para('confirmar:5:tok_master')).toBe('clave-2')
  })

  it('despues de olvidar, la misma operacion es un pedido nuevo', () => {
    const claves = new ClavesDeIdempotencia(generadorDePrueba())
    claves.para('reservar:5')

    claves.olvidar('reservar:5')

    expect(claves.para('reservar:5')).toBe('clave-2')
  })

  it('por defecto genera UUIDs distintos', () => {
    const claves = new ClavesDeIdempotencia()

    expect(claves.para('a')).not.toBe(claves.para('b'))
    expect(claves.para('a')).toMatch(/^[0-9a-f-]{36}$/)
  })
})

describe('encabezadoIfMatch', () => {
  it('manda la version entre comillas, como el ETag', () => {
    expect(encabezadoIfMatch({ version: 3 })).toEqual({ 'If-Match': '"3"' })
    expect(encabezadoIfMatch({ version: 0 })).toEqual({ 'If-Match': '"0"' })
  })

  it('sin version no manda precondicion', () => {
    expect(encabezadoIfMatch({ version: null })).toEqual({})
    expect(encabezadoIfMatch({})).toEqual({})
  })
})
