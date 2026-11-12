// Cliente HTTP mínimo para la API de Hermanus.
// - Envía siempre las cookies (sesión).
// - En peticiones que modifican datos, añade la cabecera CSRF que Spring
//   Security espera (X-XSRF-TOKEN), leyendo la cookie XSRF-TOKEN.

export class ErrorApi extends Error {
  readonly estado: number

  constructor(estado: number) {
    super(`Error ${estado}`)
    this.estado = estado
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
    throw new ErrorApi(respuesta.status)
  }
  if (respuesta.status === 204) {
    return undefined as T
  }
  return (await respuesta.json()) as T
}

// ---- Tipos que devuelve el backend ----

export type Rol = 'HERMANO_MAYOR' | 'SECRETARIO' | 'TESORERO' | 'JUNTA'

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
  numeroHermano: number | null
  numeroRegistro: number
  nombreCompleto: string
  fechaAlta: string
  aniosAntiguedad: number
  estado: 'ACTIVO' | 'BAJA'
}

// ---- Llamadas ----

export const api = {
  prepararCsrf: () => peticion<void>('GET', '/api/auth/csrf'),
  login: (email: string, password: string) =>
    peticion<UsuarioActual>('POST', '/api/auth/login', { email, password }),
  logout: () => peticion<void>('POST', '/api/auth/logout'),
  yo: () => peticion<UsuarioActual>('GET', '/api/auth/yo'),
  censo: (slug: string) => peticion<HermanoResumen[]>('GET', `/api/h/${slug}/hermanos`),
}
