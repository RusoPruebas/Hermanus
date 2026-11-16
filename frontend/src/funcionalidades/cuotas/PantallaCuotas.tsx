import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  api,
  euros,
  formatoFecha,
  mensajeError,
  NOMBRE_PERIODICIDAD,
  pdf,
  type Cuota,
  type Membresia,
  type Moroso,
  type Periodicidad,
  type ResumenEmision,
} from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alVerRecibos: (emision: ResumenEmision) => void
  alVerHermano: (id: string) => void
}

type Pestana = 'emisiones' | 'morosos' | 'cuotas'

const PESTANAS: { id: Pestana; texto: string }[] = [
  { id: 'emisiones', texto: 'Emisiones' },
  { id: 'morosos', texto: 'Morosos' },
  { id: 'cuotas', texto: 'Cuotas' },
]

export function PantallaCuotas({ hermandad, alVerRecibos, alVerHermano }: Props) {
  const [pestana, setPestana] = useState<Pestana>('emisiones')
  const esTesorero = hermandad.rol === 'TESORERO'

  return (
    <>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">{hermandad.hermandad}</span>
          <h1>Cuotas y recibos</h1>
        </div>
      </header>

      <div className="segmentado pestanas" role="tablist" aria-label="Secciones de cuotas">
        {PESTANAS.map((p) => (
          <button
            key={p.id}
            role="tab"
            aria-selected={pestana === p.id}
            className={pestana === p.id ? 'segmento-activo' : ''}
            onClick={() => setPestana(p.id)}
          >
            {p.texto}
          </button>
        ))}
      </div>

      {pestana === 'emisiones' && (
        <Emisiones hermandad={hermandad} esTesorero={esTesorero} alVerRecibos={alVerRecibos} />
      )}
      {pestana === 'morosos' && <Morosos hermandad={hermandad} alVerHermano={alVerHermano} />}
      {pestana === 'cuotas' && <Cuotas hermandad={hermandad} esTesorero={esTesorero} />}
    </>
  )
}

// ---------------------------------------------------------------------------
// Emisiones
// ---------------------------------------------------------------------------

function Emisiones({ hermandad, esTesorero, alVerRecibos }: {
  hermandad: Membresia
  esTesorero: boolean
  alVerRecibos: (emision: ResumenEmision) => void
}) {
  const [emisiones, setEmisiones] = useState<ResumenEmision[] | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const cargar = useCallback(() => {
    api.emisiones(hermandad.slug)
      .then(setEmisiones)
      .catch((e) => setError(mensajeError(e, 'No se han podido cargar las emisiones.')))
  }, [hermandad.slug])

  useEffect(cargar, [cargar])

  async function regenerar(e: ResumenEmision) {
    setMensaje(null)
    setError(null)
    try {
      const r = await api.regenerar(hermandad.slug, e.id)
      setMensaje(r.recibosGenerados === 0
        ? `${e.cuota} ${e.periodo}: no faltaba ningún recibo.`
        : `${e.cuota} ${e.periodo}: se han creado ${r.recibosGenerados} recibos nuevos.`)
      cargar()
    } catch (err) {
      setError(mensajeError(err, 'No se han podido regenerar los recibos.'))
    }
  }

  if (error && !emisiones) return <p className="aviso" role="alert">{error}</p>
  if (!emisiones) return <p>Cargando…</p>

  return (
    <section>
      {esTesorero && <FormularioEmitir hermandad={hermandad} alEmitir={(texto) => { setMensaje(texto); cargar() }} />}
      {mensaje && <p className="exito" role="status">{mensaje}</p>}
      {error && <p className="aviso" role="alert">{error}</p>}

      {emisiones.length === 0 ? (
        <p className="panel">Todavía no se ha emitido ningún recibo.{esTesorero && ' Cree primero una cuota en la pestaña "Cuotas" y emita sus recibos arriba.'}</p>
      ) : (
        <div className="lista-emisiones">
          {emisiones.map((e) => {
            const progreso = e.recibos === 0 ? 0 : Math.round((e.pagados / e.recibos) * 100)
            return (
              <article key={e.id} className="tarjeta-emision">
                <div className="emision-titulo">
                  <h3>{e.cuota} · {e.periodo}</h3>
                  <span className="emision-fechas">
                    Emitida el {formatoFecha(e.fechaEmision)} · vence el {formatoFecha(e.fechaVencimiento)}
                  </span>
                </div>
                <dl className="emision-cifras">
                  <div><dt>Recibos</dt><dd>{e.recibos}</dd></div>
                  <div><dt>Pagados</dt><dd>{e.pagados}</dd></div>
                  <div><dt>Pendientes</dt><dd>{e.pendientes}</dd></div>
                  <div><dt>Cobrado</dt><dd>{euros(e.cobrado)}</dd></div>
                </dl>
                <div className="barra-progreso" role="progressbar" aria-valuenow={progreso} aria-valuemin={0} aria-valuemax={100} aria-label="Recibos pagados">
                  <span style={{ width: `${progreso}%` }} />
                </div>
                <div className="acciones-emision">
                  <button onClick={() => alVerRecibos(e)}>Ver recibos</button>
                  {e.pendientes > 0 && (
                    <a className="boton-secundario" href={pdf.emision(hermandad.slug, e.id)} target="_blank" rel="noopener">
                      Imprimir pendientes (PDF)
                    </a>
                  )}
                  {esTesorero && (
                    <button className="secundario" onClick={() => regenerar(e)}>Añadir recibos de altas nuevas</button>
                  )}
                </div>
              </article>
            )
          })}
        </div>
      )}
    </section>
  )
}

function FormularioEmitir({ hermandad, alEmitir }: { hermandad: Membresia; alEmitir: (mensaje: string) => void }) {
  const [cuotas, setCuotas] = useState<Cuota[]>([])
  const [cuotaId, setCuotaId] = useState('')
  const [periodo, setPeriodo] = useState(String(new Date().getFullYear()))
  const [vencimiento, setVencimiento] = useState(`${new Date().getFullYear()}-12-31`)
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  useEffect(() => {
    api.cuotas(hermandad.slug).then((c) => setCuotas(c.filter((x) => x.activa))).catch(() => setCuotas([]))
  }, [hermandad.slug])

  const cuota = cuotas.find((c) => c.id === cuotaId)
  const ejemplo: Record<Periodicidad, string> = { ANUAL: '2026', SEMESTRAL: '2026-S1', TRIMESTRAL: '2026-T1', MENSUAL: '2026-03' }

  async function emitir(evento: FormEvent) {
    evento.preventDefault()
    setEnviando(true)
    setError(null)
    try {
      const r = await api.emitir(hermandad.slug, { cuotaId, periodo, fechaVencimiento: vencimiento })
      alEmitir(`Se han emitido ${r.recibosGenerados} recibos de ${cuota?.nombre} ${periodo.toUpperCase()}.`)
    } catch (e) {
      setError(mensajeError(e, 'No se han podido emitir los recibos.'))
    } finally {
      setEnviando(false)
    }
  }

  if (cuotas.length === 0) return null

  return (
    <form className="panel formulario-linea" onSubmit={emitir}>
      <h3>Emitir recibos</h3>
      <p className="subtitulo">Se crea un recibo para cada hermano activo.</p>
      <div className="tres-columnas">
        <div>
          <label htmlFor="cuota">Cuota</label>
          <select id="cuota" value={cuotaId} onChange={(e) => setCuotaId(e.target.value)} required>
            <option value="">Elija una cuota…</option>
            {cuotas.map((c) => (
              <option key={c.id} value={c.id}>{c.nombre} ({euros(c.importe)})</option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="periodo">Periodo</label>
          <input id="periodo" value={periodo} onChange={(e) => setPeriodo(e.target.value)} required />
          {cuota && <p className="ayuda">Formato para cuota {NOMBRE_PERIODICIDAD[cuota.periodicidad].toLowerCase()}: {ejemplo[cuota.periodicidad]}</p>}
        </div>
        <div>
          <label htmlFor="vencimiento">Fecha de vencimiento</label>
          <input id="vencimiento" type="date" value={vencimiento} onChange={(e) => setVencimiento(e.target.value)} required />
        </div>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="acciones">
        <button type="submit" disabled={!cuotaId || !periodo || enviando}>
          {enviando ? 'Emitiendo…' : 'Emitir recibos'}
        </button>
      </div>
    </form>
  )
}

// ---------------------------------------------------------------------------
// Morosos
// ---------------------------------------------------------------------------

function Morosos({ hermandad, alVerHermano }: { hermandad: Membresia; alVerHermano: (id: string) => void }) {
  const [minimo, setMinimo] = useState(1)
  const [morosos, setMorosos] = useState<Moroso[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setMorosos(null)
    api.morosos(hermandad.slug, minimo)
      .then(setMorosos)
      .catch((e) => setError(mensajeError(e, 'No se ha podido cargar la lista de morosos.')))
  }, [hermandad.slug, minimo])

  if (error) return <p className="aviso" role="alert">{error}</p>

  const deudaTotal = (morosos ?? []).reduce((s, m) => s + m.deuda, 0)

  return (
    <section className="panel">
      <div className="panel-filtros">
        <div>
          <label htmlFor="minimo">Mostrar hermanos con al menos</label>
          <select id="minimo" value={minimo} onChange={(e) => setMinimo(Number(e.target.value))}>
            <option value={1}>1 recibo vencido</option>
            <option value={2}>2 recibos vencidos</option>
            <option value={3}>3 recibos vencidos</option>
          </select>
        </div>
        {morosos && morosos.length > 0 && (
          <p className="resumen-morosos">{morosos.length} hermanos · deuda total {euros(deudaTotal)}</p>
        )}
      </div>

      {!morosos && <p>Cargando…</p>}
      {morosos && morosos.length === 0 && <p>No hay hermanos con recibos vencidos sin pagar.</p>}
      {morosos && morosos.length > 0 && (
        <div className="tabla-desplazable">
          <table>
            <thead>
              <tr>
                <th scope="col">Nº</th>
                <th scope="col">Hermano</th>
                <th scope="col">Recibos vencidos</th>
                <th scope="col">Deuda</th>
                <th scope="col">Vencido desde</th>
                <th scope="col"><span className="solo-lectores">Acciones</span></th>
              </tr>
            </thead>
            <tbody>
              {morosos.map((m) => (
                <tr key={m.hermanoId}>
                  <td className="numero">{m.numeroHermano ?? '—'}</td>
                  <td className="nombre-hermano">{m.nombreCompleto}</td>
                  <td>{m.recibosVencidos}</td>
                  <td className="importe-celda">{euros(m.deuda)}</td>
                  <td>{formatoFecha(m.vencidoDesde)}</td>
                  <td className="derecha">
                    <button className="enlace" onClick={() => alVerHermano(m.hermanoId)}>Ver ficha</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

// ---------------------------------------------------------------------------
// Cuotas definidas
// ---------------------------------------------------------------------------

function Cuotas({ hermandad, esTesorero }: { hermandad: Membresia; esTesorero: boolean }) {
  const [cuotas, setCuotas] = useState<Cuota[] | null>(null)
  const [nombre, setNombre] = useState('')
  const [importe, setImporte] = useState('')
  const [periodicidad, setPeriodicidad] = useState<Periodicidad>('ANUAL')
  const [error, setError] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)

  const cargar = useCallback(() => {
    api.cuotas(hermandad.slug).then(setCuotas).catch((e) => setError(mensajeError(e, 'No se han podido cargar las cuotas.')))
  }, [hermandad.slug])

  useEffect(cargar, [cargar])

  async function crear(evento: FormEvent) {
    evento.preventDefault()
    setError(null)
    setMensaje(null)
    const valor = Number(importe.replace(',', '.'))
    if (Number.isNaN(valor) || valor < 0) {
      setError('Escriba un importe válido, por ejemplo 30 o 30,50.')
      return
    }
    try {
      const creada = await api.crearCuota(hermandad.slug, { nombre, importe: valor, periodicidad })
      setMensaje(`Cuota "${creada.nombre}" creada. Ya puede emitir sus recibos en la pestaña "Emisiones".`)
      setNombre('')
      setImporte('')
      cargar()
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido crear la cuota.'))
    }
  }

  return (
    <section className="rejilla-cuotas">
      <div className="panel">
        <h3>Cuotas definidas</h3>
        {!cuotas && <p>Cargando…</p>}
        {cuotas && cuotas.length === 0 && <p>Todavía no hay cuotas.</p>}
        {cuotas && cuotas.length > 0 && (
          <ul className="lista-cuotas">
            {cuotas.map((c) => (
              <li key={c.id}>
                <span className="nombre-hermano">{c.nombre}</span>
                <span>{NOMBRE_PERIODICIDAD[c.periodicidad]}</span>
                <strong className="importe-celda">{euros(c.importe)}</strong>
              </li>
            ))}
          </ul>
        )}
      </div>

      {esTesorero && (
        <form className="panel" onSubmit={crear}>
          <h3>Nueva cuota</h3>
          <label htmlFor="nombre-cuota">Nombre</label>
          <input id="nombre-cuota" value={nombre} onChange={(e) => setNombre(e.target.value)} placeholder="Ejemplo: Cuota anual" required />
          <div className="dos-columnas">
            <div>
              <label htmlFor="importe">Importe (€)</label>
              <input id="importe" inputMode="decimal" value={importe} onChange={(e) => setImporte(e.target.value)} placeholder="30,00" required />
            </div>
            <div>
              <label htmlFor="periodicidad">Periodicidad</label>
              <select id="periodicidad" value={periodicidad} onChange={(e) => setPeriodicidad(e.target.value as Periodicidad)}>
                {(Object.keys(NOMBRE_PERIODICIDAD) as Periodicidad[]).map((p) => (
                  <option key={p} value={p}>{NOMBRE_PERIODICIDAD[p]}</option>
                ))}
              </select>
            </div>
          </div>
          {error && <p className="error" role="alert">{error}</p>}
          {mensaje && <p className="exito" role="status">{mensaje}</p>}
          <div className="acciones">
            <button type="submit" disabled={!nombre.trim() || !importe.trim()}>Crear cuota</button>
          </div>
        </form>
      )}
    </section>
  )
}
