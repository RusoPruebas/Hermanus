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

/** Envío de ficheros (multipart). El navegador pone el Content-Type con su separador. */
async function enviarFormulario<T>(ruta: string, formulario: FormData): Promise<T> {
  const cabeceras: Record<string, string> = { Accept: 'application/json' }
  const token = leerCookie('XSRF-TOKEN')
  if (token) {
    cabeceras['X-XSRF-TOKEN'] = decodeURIComponent(token)
  }
  const respuesta = await fetch(ruta, { method: 'POST', headers: cabeceras, credentials: 'same-origin', body: formulario })
  if (!respuesta.ok) {
    let detalle: string | null = null
    try {
      detalle = ((await respuesta.json()) as { detail?: string }).detail ?? null
    } catch {
      // sin cuerpo JSON
    }
    throw new ErrorApi(respuesta.status, detalle)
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

export interface ActualizarHermano {
  nombre: string
  apellido1: string
  apellido2: string | null
  fechaNacimiento: string | null
  dni: string | null
  telefonoMovil: string | null
  telefonoFijo: string | null
  email: string | null
  direccion: Direccion | null
  version: number
}

export type Periodicidad = 'ANUAL' | 'SEMESTRAL' | 'TRIMESTRAL' | 'MENSUAL'
export type MetodoPago = 'EFECTIVO' | 'TRANSFERENCIA' | 'DOMICILIACION' | 'BIZUM' | 'OTRO'
export type EstadoRecibo = 'PENDIENTE' | 'PAGADO' | 'ANULADO'

export interface Cuota {
  id: string
  nombre: string
  importe: number
  periodicidad: Periodicidad
  activa: boolean
}

export interface ResumenEmision {
  id: string
  periodo: string
  cuota: string
  importe: number
  fechaEmision: string
  fechaVencimiento: string
  recibos: number
  pendientes: number
  pagados: number
  cobrado: number
}

export interface ReciboVista {
  id: string
  numero: string
  hermanoId: string
  titularNombre: string
  numeroHermano: number | null
  importe: number
  estado: EstadoRecibo
  fechaPago: string | null
  metodoPago: MetodoPago | null
  motivoAnulacion: string | null
  cuota: string
  periodo: string
  fechaVencimiento: string
  vencido: boolean
}

export interface Moroso {
  hermanoId: string
  nombreCompleto: string
  numeroHermano: number | null
  recibosVencidos: number
  deuda: number
  vencidoDesde: string
}

export type EstadoActa = 'BORRADOR' | 'PENDIENTE_FIRMA' | 'FIRMADA' | 'HISTORICA'

export interface TipoCabildo {
  id: string
  nombre: string
  activo: boolean
}

export interface ResultadoActa {
  id: string
  numero: string | null
  titulo: string | null
  fecha: string
  tipo: string
  estado: EstadoActa
  origen: 'NATIVA' | 'IMPORTADA'
  fragmento: string | null
}

export interface AsistenteActa {
  hermanoId?: string | null
  nombre: string
  cargo: string | null
}

export interface PuntoActa {
  titulo: string
  desarrollo: string | null
  acuerdo: string | null
}

export interface DetalleActa {
  id: string
  numero: string | null
  titulo: string | null
  tipoCabildoId: string
  tipoCabildo: string
  fecha: string
  horaInicio: string | null
  horaFin: string | null
  lugar: string | null
  convocatoria: 'PRIMERA' | 'SEGUNDA' | null
  numAsistentes: number | null
  estado: EstadoActa
  origen: 'NATIVA' | 'IMPORTADA'
  firmadaEn: string | null
  asistentes: AsistenteActa[]
  puntos: PuntoActa[]
  version: number
}

export interface DatosActa {
  tipoCabildoId: string
  titulo: string | null
  fecha: string
  horaInicio: string | null
  horaFin: string | null
  lugar: string | null
  convocatoria: 'PRIMERA' | 'SEGUNDA' | null
  numAsistentes: number | null
  asistentes: AsistenteActa[]
  puntos: PuntoActa[]
  version?: number
}

export interface AnalisisDocx {
  nombreFichero: string
  titulo: string | null
  fecha: string | null
  tipoCabildoId: string | null
  tipoCabildo: string | null
  texto: string | null
  extracto: string | null
  avisos: string[]
  error: string | null
}

export type CampoDestino =
  | 'NOMBRE' | 'APELLIDOS' | 'APELLIDO1' | 'APELLIDO2' | 'FECHA_ALTA' | 'FECHA_NACIMIENTO' | 'DNI'
  | 'TELEFONO_MOVIL' | 'TELEFONO_FIJO' | 'EMAIL' | 'CALLE' | 'CODIGO_POSTAL' | 'LOCALIDAD' | 'PROVINCIA'
  | 'NUMERO_ORIGEN' | 'LIBRO' | 'FOLIO' | 'ORDEN'

export interface AnalisisCenso {
  nombreFichero: string
  formato: 'ACCESS' | 'XLSX' | 'CSV'
  totalFilas: number
  columnas: { indice: number; nombre: string; ejemplos: string[] }[]
  propuesta: Partial<Record<CampoDestino, number>>
  campos: { campo: CampoDestino; etiqueta: string; obligatorio: boolean }[]
  avisos: string[]
}

export interface IncidenciaImportacion {
  campo: string
  nivel: 'ERROR' | 'AVISO'
  mensaje: string
}

export interface InformeImportacion {
  id: string
  estado: 'ANALIZADA' | 'CONFIRMADA' | 'CANCELADA' | 'CADUCADA'
  nombreFichero: string
  formato: string
  total: number
  validas: number
  avisos: number
  errores: number
  caducaEn: string
  confirmadaEn: string | null
  filas: {
    fila: number
    resultado: 'AVISO' | 'ERROR'
    nombre: string | null
    apellidos: string
    fechaAlta: string | null
    incidencias: IncidenciaImportacion[]
  }[]
}

// ---- Llamadas ----

const censo = (slug: string) => `/api/h/${slug}/hermanos`
const base = (slug: string) => `/api/h/${slug}`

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
  actualizar: (slug: string, id: string, datos: ActualizarHermano) =>
    peticion<Ficha>('PUT', `${censo(slug)}/${id}`, datos),
  recibosDeHermano: (slug: string, id: string) => peticion<ReciboVista[]>('GET', `${censo(slug)}/${id}/recibos`),

  cuotas: (slug: string) => peticion<Cuota[]>('GET', `${base(slug)}/cuotas`),
  crearCuota: (slug: string, datos: { nombre: string; importe: number; periodicidad: Periodicidad }) =>
    peticion<Cuota>('POST', `${base(slug)}/cuotas`, datos),
  emisiones: (slug: string) => peticion<ResumenEmision[]>('GET', `${base(slug)}/emisiones`),
  emitir: (slug: string, datos: { cuotaId: string; periodo: string; fechaVencimiento: string }) =>
    peticion<{ emisionId: string; recibosGenerados: number }>('POST', `${base(slug)}/emisiones`, datos),
  regenerar: (slug: string, emisionId: string) =>
    peticion<{ emisionId: string; recibosGenerados: number }>('POST', `${base(slug)}/emisiones/${emisionId}/regenerar`),
  recibosDeEmision: (slug: string, emisionId: string, estado?: EstadoRecibo) =>
    peticion<ReciboVista[]>('GET', `${base(slug)}/emisiones/${emisionId}/recibos${estado ? `?estado=${estado}` : ''}`),
  morosos: (slug: string, minimoRecibos = 1) =>
    peticion<Moroso[]>('GET', `${base(slug)}/morosos?minimoRecibos=${minimoRecibos}`),
  pagar: (slug: string, reciboId: string, datos: { metodo: MetodoPago; fecha?: string }) =>
    peticion<ReciboVista>('POST', `${base(slug)}/recibos/${reciboId}/pago`, datos),
  deshacerPago: (slug: string, reciboId: string) =>
    peticion<ReciboVista>('POST', `${base(slug)}/recibos/${reciboId}/deshacer-pago`),
  anular: (slug: string, reciboId: string, motivo: string) =>
    peticion<ReciboVista>('POST', `${base(slug)}/recibos/${reciboId}/anulacion`, { motivo }),

  tiposCabildo: (slug: string) => peticion<TipoCabildo[]>('GET', `${base(slug)}/tipos-cabildo`),
  crearTipoCabildo: (slug: string, nombre: string) =>
    peticion<TipoCabildo>('POST', `${base(slug)}/tipos-cabildo`, { nombre }),
  buscarActas: (slug: string, filtros: { texto?: string; tipo?: string; desde?: string; hasta?: string }) => {
    const parametros = new URLSearchParams()
    Object.entries(filtros).forEach(([clave, valor]) => valor && parametros.set(clave, valor))
    return peticion<ResultadoActa[]>('GET', `${base(slug)}/actas?${parametros}`)
  },
  acta: (slug: string, id: string) => peticion<DetalleActa>('GET', `${base(slug)}/actas/${id}`),
  crearActa: (slug: string, datos: DatosActa) => peticion<DetalleActa>('POST', `${base(slug)}/actas`, datos),
  modificarActa: (slug: string, id: string, datos: DatosActa) =>
    peticion<DetalleActa>('PUT', `${base(slug)}/actas/${id}`, datos),
  cerrarActa: (slug: string, id: string) => peticion<DetalleActa>('POST', `${base(slug)}/actas/${id}/cerrar`),
  reabrirActa: (slug: string, id: string) => peticion<DetalleActa>('POST', `${base(slug)}/actas/${id}/reabrir`),
  eliminarActa: (slug: string, id: string) => peticion<void>('DELETE', `${base(slug)}/actas/${id}`),
  subirActaFirmada: (slug: string, id: string, fichero: File) => {
    const formulario = new FormData()
    formulario.append('fichero', fichero)
    return enviarFormulario<DetalleActa>(`${base(slug)}/actas/${id}/firmada`, formulario)
  },
  analizarDocx: (slug: string, ficheros: File[]) => {
    const formulario = new FormData()
    ficheros.forEach((f) => formulario.append('ficheros', f))
    return enviarFormulario<AnalisisDocx[]>(`${base(slug)}/actas/importacion/analizar`, formulario)
  },
  importarActas: (slug: string, actas: { tipoCabildoId: string; titulo: string | null; fecha: string; texto: string }[]) =>
    peticion<{ importadas: number; ids: string[] }>('POST', `${base(slug)}/actas/importacion`, actas),

  analizarCenso: (slug: string, fichero: File) => {
    const formulario = new FormData()
    formulario.append('fichero', fichero)
    return enviarFormulario<AnalisisCenso>(`${base(slug)}/importaciones/censo/analizar`, formulario)
  },
  validarCenso: (slug: string, fichero: File, mapeo: Partial<Record<CampoDestino, number>>, convertirMayusculas: boolean) => {
    const formulario = new FormData()
    formulario.append('fichero', fichero)
    // Las opciones viajan como una "parte" JSON del formulario (@RequestPart en el backend).
    formulario.append('opciones', new Blob([JSON.stringify({ mapeo, convertirMayusculas })], { type: 'application/json' }))
    return enviarFormulario<InformeImportacion>(`${base(slug)}/importaciones/censo/validar`, formulario)
  },
  confirmarImportacion: (slug: string, id: string) =>
    peticion<{ importados: number }>('POST', `${base(slug)}/importaciones/censo/${id}/confirmar`),
  cancelarImportacion: (slug: string, id: string) =>
    peticion<void>('POST', `${base(slug)}/importaciones/censo/${id}/cancelar`),

  baja: (slug: string, id: string, datos: { motivo: MotivoBaja; fecha?: string; observaciones?: string }) =>
    peticion<HermanoResumen>('POST', `${censo(slug)}/${id}/baja`, datos),
}

/** URLs de los PDF: se abren en una pestaña nueva (la cookie de sesión viaja sola). */
export const pdf = {
  acta: (slug: string, actaId: string) => `${base(slug)}/actas/${actaId}/pdf`,
  actaFirmada: (slug: string, actaId: string) => `${base(slug)}/actas/${actaId}/firmada`,
  recibo: (slug: string, reciboId: string) => `${base(slug)}/recibos/${reciboId}/pdf`,
  emision: (slug: string, emisionId: string, estado: EstadoRecibo | 'TODOS' = 'PENDIENTE') =>
    `${base(slug)}/emisiones/${emisionId}/recibos/pdf?estado=${estado}`,
}

// ---- Utilidades de presentación ----

const formatoEuros = new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' })
export const euros = (importe: number) => formatoEuros.format(importe)

export const NOMBRE_METODO: Record<MetodoPago, string> = {
  EFECTIVO: 'Efectivo',
  TRANSFERENCIA: 'Transferencia',
  DOMICILIACION: 'Domiciliación',
  BIZUM: 'Bizum',
  OTRO: 'Otro',
}

export const NOMBRE_PERIODICIDAD: Record<Periodicidad, string> = {
  ANUAL: 'Anual',
  SEMESTRAL: 'Semestral',
  TRIMESTRAL: 'Trimestral',
  MENSUAL: 'Mensual',
}

export const NOMBRE_ESTADO_RECIBO: Record<EstadoRecibo, string> = {
  PENDIENTE: 'Pendiente',
  PAGADO: 'Pagado',
  ANULADO: 'Anulado',
}

export const NOMBRE_ESTADO_ACTA: Record<EstadoActa, string> = {
  BORRADOR: 'Borrador',
  PENDIENTE_FIRMA: 'Pendiente de firma',
  FIRMADA: 'Firmada',
  HISTORICA: 'Histórica',
}

export const puedeVerCenso = (rol: Rol) => rol !== 'JUNTA'

export const puedeVerCuotas = (rol: Rol) => rol === 'HERMANO_MAYOR' || rol === 'SECRETARIO' || rol === 'TESORERO'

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
    if (e.estado === 409) return 'Otra persona ha modificado esta ficha mientras la editaba. Vuelva a abrirla para ver los cambios.'
    if (e.estado === 400) return 'Revise los datos: hay algún campo vacío o con un formato incorrecto.'
  }
  return porDefecto
}
