import { describe, expect, it } from 'vitest'
import { ClavesDeIdempotencia, encabezadoIfMatch, holdSigueVigente } from './concurrencia'
import { type TurnoDTO } from './turnoEnHold'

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

describe('holdSigueVigente (DEF-22)', () => {
  // "Ahora" fijo y en hora local: reservado a las 11:58, el hold vence a las 12:03.
  const AHORA = new Date(2026, 10, 30, 12, 0, 0).getTime()
  const reservado: TurnoDTO = {
    id: 5, estado: 'EN_HOLD', fechaHora: '2026-12-02T09:00:00', pacienteId: 7,
    inicioHold: '2026-11-30T11:58:00', copago: 20000, version: 1,
  }

  it('un hold que solo cambio de version (copago revalidado) sigue vigente', () => {
    const revalidado = { ...reservado, copago: 6000, coberturaAutorizada: true, version: 2 }

    expect(holdSigueVigente(reservado, revalidado, AHORA)).toBe(true)
  })

  it('un turno que ya no esta EN_HOLD no sigue', () => {
    expect(holdSigueVigente(reservado, { ...reservado, estado: 'CONFIRMADO', version: 2 }, AHORA)).toBe(false)
    expect(holdSigueVigente(reservado, { ...reservado, estado: 'DISPONIBLE', pacienteId: null, version: 2 }, AHORA)).toBe(false)
  })

  it('el hold de otro paciente no sigue', () => {
    expect(holdSigueVigente(reservado, { ...reservado, pacienteId: 8, version: 2 }, AHORA)).toBe(false)
  })

  it('un hold vencido no sigue aunque el barrido todavia no lo libero', () => {
    const vencido = { ...reservado, inicioHold: '2026-11-30T11:50:00', version: 2 }

    expect(holdSigueVigente(reservado, vencido, AHORA)).toBe(false)
  })
})
