// Cliente HTTP mínimo para la API de Hermanus.
// - Envía siempre las cookies (sesión).
// - En peticiones que modifican datos, añade la cabecera CSRF que Spring
//   Security espera (X-XSRF-TOKEN), leyendo la cookie XSRF-TOKEN.
// - Si el backend devuelve un error con "detail" (ProblemDetail), lo conserva
//   para mostrárselo al usuario tal cual.

export class ErrorApi extends Error {
  readonly estado: number
  readonly detalle: string | null

  constructor(estado: number, detalle: string | null) {
    super(detalle ?? `Error ${estado}`)
    this.estado = estado
    this.detalle = detalle
  }
}

function leerCookie(nombre: string): string | undefined {
  return document.cookie
    .split('; ')
    .find((c) => c.startsWith(`${nombre}=`))
    ?.split('=')[1]
}

async function peticion<T>(metodo: string, ruta: string, cuerpo?: unknown): Promise<T> {
  const cabeceras: Record<string, string> = { Accept: 'application/json' }
  if (cuerpo !== undefined) {
    cabeceras['Content-Type'] = 'application/json'
  }
  if (metodo !== 'GET') {
    const token = leerCookie('XSRF-TOKEN')
    if (token) {
      cabeceras['X-XSRF-TOKEN'] = decodeURIComponent(token)
    }
  }

  const respuesta = await fetch(ruta, {
    method: metodo,
    headers: cabeceras,
    credentials: 'same-origin',
    body: cuerpo === undefined ? undefined : JSON.stringify(cuerpo),
  })

  if (!respuesta.ok) {
    let detalle: string | null = null
    try {
      const problema = (await respuesta.json()) as { detail?: string }
      detalle = problema.detail ?? null
    } catch {
      // sin cuerpo JSON
    }
    throw new ErrorApi(respuesta.status, detalle)
  }
  if (respuesta.status === 204) {
    return undefined as T
  }
  return (await respuesta.json()) as T
}

// ---- Tipos que devuelve el backend ----

export type Rol = 'HERMANO_MAYOR' | 'SECRETARIO' | 'TESORERO' | 'JUNTA'
export type MotivoBaja = 'VOLUNTARIA' | 'FALLECIMIENTO' | 'IMPAGO' | 'EXPULSION' | 'OTRO'

export interface Membresia {
  slug: string
  hermandad: string
  rol: Rol
  cargo: string | null
}

export interface UsuarioActual {
  email: string
  nombre: string
  hermandades: Membresia[]
}

export interface HermanoResumen {
  id: string
  numeroHermano: number | null
  numeroRegistro: number
  nombreCompleto: string
  fechaAlta: string
  aniosAntiguedad: number
  estado: 'ACTIVO' | 'BAJA'
}

export interface Direccion {
  calle: string | null
  codigoPostal: string | null
  localidad: string | null
  provincia: string | null
}

export interface Movimiento {
  fecha: string
  tipo: 'ALTA' | 'BAJA' | 'READMISION'
  motivo: MotivoBaja | null
}

export interface Ficha {
  id: string
  numeroHermano: number | null
  numeroRegistro: number
  nombre: string
  apellido1: string
  apellido2: string | null
  fechaNacimiento: string | null
  fechaAlta: string
  aniosAntiguedad: number
  estado: 'ACTIVO' | 'BAJA'
  fechaBaja: string | null
  motivoBaja: MotivoBaja | null
  dniEnmascarado: string | null
  telefonoMovil: string | null
  telefonoFijo: string | null
  email: string | null
  direccion: Direccion | null
  historial: Movimiento[]
  version: number
}

export interface NuevoHermano {
  nombre: string
  apellido1: string
  apellido2?: string
  fechaNacimiento?: string
  fechaAlta?: string
}

// ---- Llamadas ----

const censo = (slug: string) => `/api/h/${slug}/hermanos`

export const api = {
  prepararCsrf: () => peticion<void>('GET', '/api/auth/csrf'),
  login: (email: string, password: string) =>
    peticion<UsuarioActual>('POST', '/api/auth/login', { email, password }),
  logout: () => peticion<void>('POST', '/api/auth/logout'),
  yo: () => peticion<UsuarioActual>('GET', '/api/auth/yo'),

  censo: (slug: string) => peticion<HermanoResumen[]>('GET', censo(slug)),
  ficha: (slug: string, id: string) => peticion<Ficha>('GET', `${censo(slug)}/${id}`),
  verDni: (slug: string, id: string) => peticion<{ dni: string }>('GET', `${censo(slug)}/${id}/dni`),
  alta: (slug: string, datos: NuevoHermano) => peticion<HermanoResumen>('POST', censo(slug), datos),
  baja: (slug: string, id: string, datos: { motivo: MotivoBaja; fecha?: string; observaciones?: string }) =>
    peticion<HermanoResumen>('POST', `${censo(slug)}/${id}/baja`, datos),
}

// ---- Utilidades de presentación ----

/** "1968-03-01" → "01/03/1968" (sin pasar por Date, que usa UTC y puede restar un día). */
export function formatoFecha(fechaIso: string | null): string {
  if (!fechaIso) return '—'
  const [anio, mes, dia] = fechaIso.split('-')
  return `${dia}/${mes}/${anio}`
}

export const NOMBRE_MOTIVO: Record<MotivoBaja, string> = {
  VOLUNTARIA: 'Voluntaria',
  FALLECIMIENTO: 'Fallecimiento',
  IMPAGO: 'Impago',
  EXPULSION: 'Expulsión',
  OTRO: 'Otro motivo',
}

export function mensajeError(e: unknown, porDefecto: string): string {
  if (e instanceof ErrorApi) {
    if (e.detalle) return e.detalle
    if (e.estado === 403) return 'Su cargo no tiene permiso para esta operación.'
    if (e.estado === 400) return 'Revise los datos: hay algún campo vacío o con un formato incorrecto.'
  }
  return porDefecto
}
