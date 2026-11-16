import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  api,
  euros,
  formatoFecha,
  mensajeError,
  NOMBRE_ESTADO_RECIBO,
  NOMBRE_METODO,
  pdf,
  type EstadoRecibo,
  type Membresia,
  type MetodoPago,
  type ReciboVista,
  type ResumenEmision,
} from '../../api/cliente'

interface Props {
  hermandad: Membresia
  emision: ResumenEmision
  alVolver: () => void
}

type Filtro = EstadoRecibo | 'TODOS'

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'PENDIENTE', texto: 'Pendientes' },
  { id: 'PAGADO', texto: 'Pagados' },
  { id: 'ANULADO', texto: 'Anulados' },
  { id: 'TODOS', texto: 'Todos' },
]

type Accion = { tipo: 'cobrar' | 'anular'; recibo: ReciboVista } | null

const hoy = () => new Date().toLocaleDateString('sv-SE')

export function PantallaRecibos({ hermandad, emision, alVolver }: Props) {
  const [filtro, setFiltro] = useState<Filtro>('PENDIENTE')
  const [recibos, setRecibos] = useState<ReciboVista[] | null>(null)
  const [accion, setAccion] = useState<Accion>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const esTesorero = hermandad.rol === 'TESORERO'

  const cargar = useCallback(() => {
    api.recibosDeEmision(hermandad.slug, emision.id, filtro === 'TODOS' ? undefined : filtro)
      .then(setRecibos)
      .catch((e) => setError(mensajeError(e, 'No se han podido cargar los recibos.')))
  }, [hermandad.slug, emision.id, filtro])

  useEffect(cargar, [cargar])

  async function deshacer(r: ReciboVista) {
    setError(null)
    try {
      await api.deshacerPago(hermandad.slug, r.id)
      setMensaje(`Se ha deshecho el pago del recibo ${r.numero}. Vuelve a estar pendiente.`)
      cargar()
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido deshacer el pago.'))
    }
  }

  function terminar(texto: string) {
    setAccion(null)
    setMensaje(texto)
    cargar()
  }

  return (
    <section>
      <button className="enlace" onClick={alVolver}>← Volver a cuotas</button>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">Recibos · vencen el {formatoFecha(emision.fechaVencimiento)}</span>
          <h1>{emision.cuota} {emision.periodo}</h1>
        </div>
        <a className="boton-secundario" href={pdf.emision(hermandad.slug, emision.id, filtro)} target="_blank" rel="noopener">
          Imprimir esta lista (PDF)
        </a>
      </header>

      {accion?.tipo === 'cobrar' && (
        <FormularioCobro hermandad={hermandad} recibo={accion.recibo} alCancelar={() => setAccion(null)} alTerminar={terminar} />
      )}
      {accion?.tipo === 'anular' && (
        <FormularioAnulacion hermandad={hermandad} recibo={accion.recibo} alCancelar={() => setAccion(null)} alTerminar={terminar} />
      )}
      {mensaje && <p className="exito" role="status">{mensaje}</p>}
      {error && <p className="aviso" role="alert">{error}</p>}

      <section className="panel">
        <div className="panel-filtros">
          <div className="segmentado" role="group" aria-label="Filtrar por estado">
            {FILTROS.map((f) => (
              <button key={f.id} aria-pressed={filtro === f.id} className={filtro === f.id ? 'segmento-activo' : ''} onClick={() => setFiltro(f.id)}>
                {f.texto}
              </button>
            ))}
          </div>
        </div>

        {!recibos && <p>Cargando…</p>}
        {recibos && recibos.length === 0 && <p className="sin-resultados">No hay recibos con este filtro.</p>}
        {recibos && recibos.length > 0 && (
          <div className="tabla-desplazable">
            <table>
              <thead>
                <tr>
                  <th scope="col">Recibo</th>
                  <th scope="col">Nº</th>
                  <th scope="col">Hermano</th>
                  <th scope="col">Importe</th>
                  <th scope="col">Estado</th>
                  <th scope="col"><span className="solo-lectores">Acciones</span></th>
                </tr>
              </thead>
              <tbody>
                {recibos.map((r) => (
                  <tr key={r.id}>
                    <td className="numero-recibo">{r.numero}</td>
                    <td>{r.numeroHermano ?? '—'}</td>
                    <td className="nombre-hermano">{r.titularNombre}</td>
                    <td className="importe-celda">{euros(r.importe)}</td>
                    <td>
                      <EstadoPastilla recibo={r} />
                    </td>
                    <td className="derecha acciones-fila">
                      <a className="enlace-boton" href={pdf.recibo(hermandad.slug, r.id)} target="_blank" rel="noopener">PDF</a>
                      {esTesorero && r.estado === 'PENDIENTE' && (
                        <>
                          <button className="pequeno" onClick={() => setAccion({ tipo: 'cobrar', recibo: r })}>Cobrar</button>
                          <button className="enlace" onClick={() => setAccion({ tipo: 'anular', recibo: r })}>Anular</button>
                        </>
                      )}
                      {esTesorero && r.estado === 'PAGADO' && (
                        <button className="enlace" onClick={() => deshacer(r)}>Deshacer pago</button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </section>
  )
}

export function EstadoPastilla({ recibo }: { recibo: ReciboVista }) {
  if (recibo.estado === 'PAGADO') {
    return (
      <span className="pastilla pastilla-activo" title={recibo.metodoPago ? NOMBRE_METODO[recibo.metodoPago] : undefined}>
        Pagado {formatoFecha(recibo.fechaPago)}
      </span>
    )
  }
  if (recibo.estado === 'ANULADO') {
    return <span className="pastilla pastilla-baja" title={recibo.motivoAnulacion ?? undefined}>Anulado</span>
  }
  return (
    <span className={`pastilla ${recibo.vencido ? 'pastilla-vencido' : 'pastilla-pendiente'}`}>
      {recibo.vencido ? 'Vencido' : NOMBRE_ESTADO_RECIBO.PENDIENTE}
    </span>
  )
}

function FormularioCobro({ hermandad, recibo, alCancelar, alTerminar }: {
  hermandad: Membresia
  recibo: ReciboVista
  alCancelar: () => void
  alTerminar: (mensaje: string) => void
}) {
  const [metodo, setMetodo] = useState<MetodoPago>('EFECTIVO')
  const [fecha, setFecha] = useState(hoy())
  const [error, setError] = useState<string | null>(null)

  async function cobrar(evento: FormEvent) {
    evento.preventDefault()
    try {
      await api.pagar(hermandad.slug, recibo.id, { metodo, fecha })
      alTerminar(`Recibo ${recibo.numero} de ${recibo.titularNombre} cobrado (${euros(recibo.importe)}).`)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido registrar el cobro.'))
    }
  }

  return (
    <form className="panel panel-accion" onSubmit={cobrar}>
      <h3>Cobrar el recibo {recibo.numero}</h3>
      <p>{recibo.titularNombre} · <strong>{euros(recibo.importe)}</strong></p>
      <div className="dos-columnas">
        <div>
          <label htmlFor="metodo">Forma de pago</label>
          <select id="metodo" value={metodo} onChange={(e) => setMetodo(e.target.value as MetodoPago)}>
            {(Object.keys(NOMBRE_METODO) as MetodoPago[]).map((m) => (
              <option key={m} value={m}>{NOMBRE_METODO[m]}</option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="fecha-pago">Fecha del pago</label>
          <input id="fecha-pago" type="date" value={fecha} max={hoy()} onChange={(e) => setFecha(e.target.value)} required />
        </div>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="acciones">
        <button type="button" className="secundario" onClick={alCancelar}>Cancelar</button>
        <button type="submit">Confirmar el cobro</button>
      </div>
    </form>
  )
}

function FormularioAnulacion({ hermandad, recibo, alCancelar, alTerminar }: {
  hermandad: Membresia
  recibo: ReciboVista
  alCancelar: () => void
  alTerminar: (mensaje: string) => void
}) {
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState<string | null>(null)

  async function anular(evento: FormEvent) {
    evento.preventDefault()
    try {
      await api.anular(hermandad.slug, recibo.id, motivo)
      alTerminar(`Recibo ${recibo.numero} anulado.`)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido anular el recibo.'))
    }
  }

  return (
    <form className="panel panel-accion panel-peligro" onSubmit={anular}>
      <h3>Anular el recibo {recibo.numero}</h3>
      <p>{recibo.titularNombre} · {euros(recibo.importe)}. El recibo no se borra: queda anulado con su motivo.</p>
      <label htmlFor="motivo-anulacion">Motivo de la anulación</label>
      <input id="motivo-anulacion" value={motivo} onChange={(e) => setMotivo(e.target.value)} placeholder="Ejemplo: emitido por error" required />
      {error && <p className="error" role="alert">{error}</p>}
      <div className="acciones">
        <button type="button" className="secundario" onClick={alCancelar}>Cancelar</button>
        <button type="submit" className="peligro-relleno" disabled={!motivo.trim()}>Anular el recibo</button>
      </div>
    </form>
  )
}
