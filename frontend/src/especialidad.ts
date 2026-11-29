// Especialidad por sintomas (SCRUM-144): el paciente cuenta sus sintomas, el
// gateway de IA del backend sugiere una especialidad de una lista cerrada y
// esa sugerencia filtra los profesionales al reservar.
import { api, ApiError } from './api'

export const ESPECIALIDADES = {
  CLINICA_MEDICA: 'Clínica médica',
  CARDIOLOGIA: 'Cardiología',
  DERMATOLOGIA: 'Dermatología',
  GASTROENTEROLOGIA: 'Gastroenterología',
  GINECOLOGIA: 'Ginecología',
  NEUROLOGIA: 'Neurología',
  OFTALMOLOGIA: 'Oftalmología',
  OTORRINOLARINGOLOGIA: 'Otorrinolaringología',
  PEDIATRIA: 'Pediatría',
  PSIQUIATRIA: 'Psiquiatría',
  TRAUMATOLOGIA: 'Traumatología',
} as const

export type Especialidad = keyof typeof ESPECIALIDADES

export const MAX_SINTOMAS = 1000

// JSON-B omite los campos null: especialidad puede venir null o no venir.
export interface ProfesionalDTO {
  id: number
  nombre: string
  especialidad?: Especialidad | null
}

export interface SugerenciaDTO {
  especialidad: Especialidad
  urgente: boolean
  explicacion: string
  fuente: 'IA' | 'RESPALDO'
}

/** Nombre legible de la especialidad, o '' si no tiene (o es un valor que el SPA no conoce). */
export function etiquetaEspecialidad(especialidad: string | null | undefined): string {
  return especialidad && Object.hasOwn(ESPECIALIDADES, especialidad)
    ? ESPECIALIDADES[especialidad as Especialidad]
    : ''
}

export function textoProfesional(p: ProfesionalDTO): string {
  const etiqueta = etiquetaEspecialidad(p.especialidad)
  return etiqueta ? `${p.nombre} · ${etiqueta}` : p.nombre
}

// El listado ya esta cargado en la pantalla: se filtra aca en vez de volver a
// pedirlo con ?especialidad=, y "Ver todos" no necesita otro fetch.
export function filtrarPorEspecialidad<T extends ProfesionalDTO>(lista: T[], especialidad: Especialidad | null): T[] {
  return especialidad ? lista.filter((p) => p.especialidad === especialidad) : lista
}

export function sugerirEspecialidad(sintomas: string): Promise<SugerenciaDTO> {
  return api<SugerenciaDTO>('/ia/especialidad', {
    method: 'POST',
    body: JSON.stringify({ sintomas }),
  })
}

/** api() ya resuelve 400 (detail), 5xx y red; el 429 tiene un mensaje propio. */
export function mensajeDeErrorIA(err: unknown): string {
  if (err instanceof ApiError && err.estado === 429) {
    return 'Hiciste muchas consultas seguidas, probá en unos minutos.'
  }
  return err instanceof Error ? err.message : 'No se pudo consultar al asistente.'
}
