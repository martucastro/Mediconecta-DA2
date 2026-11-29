// API simulada para medir accesibilidad sin WildFly (SCRUM-154).
// Datos realistas para que cada pantalla muestre su contenido completo.
import http from 'node:http'

const dos = (n) => String(n).padStart(2, '0')
const local = (d) => `${d.getFullYear()}-${dos(d.getMonth() + 1)}-${dos(d.getDate())}T${dos(d.getHours())}:${dos(d.getMinutes())}:00`
const enDias = (n, h, m = 0) => { const d = new Date(); d.setDate(d.getDate() + n); d.setHours(h, m, 0, 0); return d }
const hoy = (h) => enDias(0, h)

const SESIONES = {
  'paciente@mediconecta.com': { id: 7, nombre: 'Sofía Gómez', email: 'paciente@mediconecta.com', rol: 'PACIENTE' },
  'profesional@mediconecta.com': { id: 2, nombre: 'Carla Benítez', email: 'profesional@mediconecta.com', rol: 'PROFESIONAL' },
  'admin@mediconecta.com': { id: 1, nombre: 'Administración', email: 'admin@mediconecta.com', rol: 'ADMINISTRADOR' },
}

const turno = (id, fecha, estado, extra = {}) => ({
  id, fechaHora: local(fecha), estado, profesionalId: 2, profesionalNombre: 'Dra. Carla Benítez',
  modalidad: 'PRESENCIAL', consultorio: 'Consultorio 4B', version: 1, ...extra,
})
const misTurnosPaciente = () => [
  turno(10, enDias(2, 14, 30), 'CONFIRMADO', { pacienteId: 7, pacienteNombre: 'Sofía Gómez', coberturaAutorizada: true, coberturaPorcentaje: 70, copago: 6000 }),
  turno(11, enDias(5, 9), 'CONFIRMADO', { pacienteId: 7, pacienteNombre: 'Sofía Gómez', modalidad: 'TELEMEDICINA', consultorio: null, copago: 4500 }),
]
const agenda = () => [
  turno(20, hoy(9), 'CONFIRMADO', { pacienteId: 7, pacienteNombre: 'Sofía Gómez', modalidad: 'TELEMEDICINA', consultorio: null }),
  turno(21, hoy(10), 'EN_HOLD', { pacienteId: 8, pacienteNombre: 'Juan Pérez', inicioHold: local(new Date(Date.now() - 60000)) }),
  turno(22, hoy(11), 'DISPONIBLE'),
  turno(23, hoy(12), 'CANCELADO', { pacienteId: 9, pacienteNombre: 'Ana Ruiz' }),
]
const disponibles = () => [1, 2, 3].flatMap((d) => [9, 10, 11, 15].map((h, i) => turno(100 + d * 10 + i, enDias(d, h), 'DISPONIBLE', i === 3 ? { modalidad: 'TELEMEDICINA', consultorio: null } : {})))
const historia = (pacienteId) => ({
  id: 1, pacienteId, fechaCreacion: local(enDias(-200, 10)), entradas: [
    { id: 1, tipo: 'DIAGNOSTICO', profesionalId: 2, fecha: local(enDias(-30, 10)), codigoCIE10: 'J06.9', descripcion: 'Infección aguda de las vías respiratorias superiores' },
    { id: 2, tipo: 'RECETA', profesionalId: 2, fecha: local(enDias(-30, 10)), medicamento: 'Ibuprofeno 400 mg', dosis: '1 comprimido cada 8 horas', diasTratamiento: 5 },
    { id: 3, tipo: 'ANTECEDENTE', profesionalId: 2, fecha: local(enDias(-120, 10)), tipoAntecedente: 'ALERGIA', detalle: 'Alergia a la penicilina' },
  ],
})
const reclamos = () => ['ENVIADO', 'PENDIENTE', 'EN_REVISION_MANUAL', 'ANULADO'].map((estado, i) => ({
  id: i + 1, turnoId: 10 + i, pacienteId: 7, numeroAutorizacion: `AUT-OS-2002-${i}`, coberturaPorcentaje: 70, monto: 14000,
  estado, intentos: estado === 'EN_REVISION_MANUAL' ? 5 : 1, ultimoError: estado === 'EN_REVISION_MANUAL' ? 'La obra social no respondió' : undefined,
  numeroPresentacion: estado === 'ENVIADO' ? 'PRES-0001' : undefined, creadoEn: local(enDias(-i, 10)), actualizadoEn: local(enDias(-i, 11)),
}))
const notificaciones = () => [1, 2].map((i) => ({ id: i, turnoId: 9 + i, canal: 'LOG', mensaje: `Tu turno #${9 + i} quedó confirmado para el ${dos(i + 1)}/12/2026 a las 14:30.`, fechaEnvio: local(enDias(-i, 12)) }))

function quien(req) {
  const h = req.headers.authorization || ''
  return Buffer.from(h.replace('Basic ', ''), 'base64').toString().split(':')[0]
}

http.createServer((req, res) => {
  let cuerpo = ''
  req.on('data', (c) => (cuerpo += c))
  req.on('end', () => {
    const json = (estado, datos) => { res.writeHead(estado, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(datos)) }
    const url = req.url.replace('/mediconecta/api', '')
    const usuario = SESIONES[quien(req)]
    if (url === '/usuarios/login') {
      const { email } = JSON.parse(cuerpo || '{}')
      return SESIONES[email] ? json(200, SESIONES[email]) : json(401, { error: 'Email o contraseña incorrectos' })
    }
    if (url === '/usuarios/profesionales') return json(200, [{ id: 2, nombre: 'Dra. Carla Benítez' }, { id: 3, nombre: 'Dr. Martín Ríos' }])
    if (url.startsWith('/turnos?profesionalId')) return json(200, disponibles())
    if (url.startsWith('/turnos/mios')) return json(200, usuario?.rol === 'PROFESIONAL' ? agenda() : misTurnosPaciente())
    let m = /^\/turnos\/(\d+)\/confirmar/.exec(url)
    if (m) return json(200, turno(Number(m[1]), enDias(1, 9), 'CONFIRMADO', { pacienteId: 7, version: 2 }))
    if (/^\/telemedicina\/turno\/\d+/.test(url)) return json(200, { turnoId: 1, rol: usuario?.rol ?? 'PACIENTE', enlace: 'https://meet.jit.si/MediConecta-demo', estado: 'CREADA' })
    if (url === '/notificaciones/mias') return json(200, notificaciones())
    m = /^\/historias\/paciente\/(\d+)/.exec(url)
    if (m) return json(200, historia(Number(m[1])))
    if (url === '/reclamos') return json(200, reclamos())
    json(404, { error: 'No existe el recurso pedido.' })
  })
}).listen(8080, () => console.log('mock 8080'))
