import { useEffect, useRef, useState } from 'react'
import { api, formatoFecha, mensajeError, pdf, type DetalleActa, type Membresia } from '../../api/cliente'
import { PastillaActa } from './PantallaActas'

interface Props {
  hermandad: Membresia
  actaId: string
  alVolver: () => void
  alEditar: () => void
}

export function PantallaActa({ hermandad, actaId, alVolver, alEditar }: Props) {
  const [acta, setActa] = useState<DetalleActa | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const [ocupado, setOcupado] = useState(false)
  const [confirmandoBorrado, setConfirmandoBorrado] = useState(false)
  const selectorFichero = useRef<HTMLInputElement>(null)
  const esSecretario = hermandad.rol === 'SECRETARIO'

  useEffect(() => {
    api.acta(hermandad.slug, actaId)
      .then(setActa)
      .catch((e) => setError(mensajeError(e, 'No se ha podido cargar el acta.')))
  }, [hermandad.slug, actaId])

  async function ejecutar(accion: () => Promise<DetalleActa>, exito: string) {
    setOcupado(true)
    setError(null)
    setMensaje(null)
    try {
      setActa(await accion())
      setMensaje(exito)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido completar la operación.'))
    } finally {
      setOcupado(false)
    }
  }

  async function eliminar() {
    try {
      await api.eliminarActa(hermandad.slug, actaId)
      alVolver()
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido eliminar el borrador.'))
    }
  }

  function subirFirmada(fichero: File | undefined) {
    if (!fichero) return
    ejecutar(() => api.subirActaFirmada(hermandad.slug, actaId, fichero),
      'Acta firmada guardada. Desde ahora el acta es definitiva y no se puede modificar.')
  }

  if (error && !acta) {
    return (
      <section>
        <button className="enlace" onClick={alVolver}>← Volver a actas</button>
        <p className="aviso" role="alert">{error}</p>
      </section>
    )
  }
  if (!acta) return <p>Cargando el acta…</p>

  const hora = (h: string | null) => (h ? h.slice(0, 5) : null)

  return (
    <section>
      <button className="enlace" onClick={alVolver}>← Volver a actas</button>

      <header className="tarjeta-ficha cabecera-acta">
        <div className="titulo-ficha">
          <span className="antetitulo">{acta.tipoCabildo}{acta.numero ? ` · Acta nº ${acta.numero}` : ''}</span>
          <h1>{acta.titulo ?? `${acta.tipoCabildo} del ${formatoFecha(acta.fecha)}`}</h1>
          <p>
            {formatoFecha(acta.fecha)}
            {hora(acta.horaInicio) && ` · de ${hora(acta.horaInicio)}${hora(acta.horaFin) ? ` a ${hora(acta.horaFin)}` : ''}`}
            {acta.lugar && ` · ${acta.lugar}`}
            {acta.convocatoria && ` · ${acta.convocatoria === 'PRIMERA' ? 'primera' : 'segunda'} convocatoria`}
          </p>
          <p><PastillaActa estado={acta.estado} />{acta.firmadaEn && <span className="nota-firma"> el {formatoFecha(acta.firmadaEn.slice(0, 10))}</span>}</p>
        </div>

        <div className="acciones-acta">
          {acta.estado === 'FIRMADA' ? (
            <a className="boton-primario" href={pdf.actaFirmada(hermandad.slug, acta.id)} target="_blank" rel="noopener">Ver el acta firmada</a>
          ) : (
            <a className="boton-secundario" href={pdf.acta(hermandad.slug, acta.id)} target="_blank" rel="noopener">
              {acta.estado === 'PENDIENTE_FIRMA' ? 'Imprimir para firmar (PDF)' : acta.estado === 'HISTORICA' ? 'Ver el texto completo (PDF)' : 'Vista previa (PDF)'}
            </a>
          )}

          {esSecretario && acta.estado === 'BORRADOR' && (
            <>
              <button className="secundario" onClick={alEditar} disabled={ocupado}>Editar</button>
              <button onClick={() => ejecutar(() => api.cerrarActa(hermandad.slug, acta.id), 'Redacción cerrada. Ya puede imprimir el acta para firmarla.')} disabled={ocupado}>
                Cerrar redacción
              </button>
            </>
          )}
          {esSecretario && acta.estado === 'PENDIENTE_FIRMA' && (
            <>
              <button onClick={() => selectorFichero.current?.click()} disabled={ocupado}>
                {ocupado ? 'Subiendo…' : 'Subir el acta firmada'}
              </button>
              <input
                ref={selectorFichero}
                type="file"
                accept="application/pdf"
                hidden
                onChange={(e) => { subirFirmada(e.target.files?.[0]); e.target.value = '' }}
              />
              <button className="secundario" onClick={() => ejecutar(() => api.reabrirActa(hermandad.slug, acta.id), 'El acta vuelve a estar en borrador.')} disabled={ocupado}>
                Reabrir para corregir
              </button>
            </>
          )}
        </div>
      </header>

      {acta.estado === 'PENDIENTE_FIRMA' && esSecretario && (
        <p className="aviso">Imprima el acta, recójala firmada por el Secretario y el Hermano Mayor, escanéela en PDF y súbala con "Subir el acta firmada".</p>
      )}
      {mensaje && <p className="exito" role="status">{mensaje}</p>}
      {error && <p className="aviso" role="alert">{error}</p>}

      {acta.origen === 'IMPORTADA' ? (
        <section className="tarjeta-ficha">
          <h3>Acta importada</h3>
          <p>Esta acta se importó desde un documento de Word antiguo. Su texto completo se incluye en el buscador y puede verlo en PDF con el botón de arriba.</p>
        </section>
      ) : (
        <div className="rejilla-acta">
          <section className="tarjeta-ficha">
            <h3>Asistentes</h3>
            {acta.asistentes.length === 0 ? <p>No se han indicado asistentes.</p> : (
              <ul className="lista-asistentes">
                {acta.asistentes.map((a, i) => (
                  <li key={i}><strong>{a.nombre}</strong>{a.cargo && <span> · {a.cargo}</span>}</li>
                ))}
              </ul>
            )}
            {acta.numAsistentes != null && <p className="nota">Total de hermanos asistentes: {acta.numAsistentes}</p>}
          </section>

          <section className="tarjeta-ficha">
            <h3>Orden del día</h3>
            {acta.puntos.length === 0 ? <p>Todavía no hay puntos.</p> : (
              <ol className="orden-del-dia">
                {acta.puntos.map((p, i) => (
                  <li key={i}>
                    <strong>{p.titulo}</strong>
                    {p.desarrollo && <p className="desarrollo">{p.desarrollo}</p>}
                    {p.acuerdo && <p className="acuerdo"><span>Acuerdo:</span> {p.acuerdo}</p>}
                  </li>
                ))}
              </ol>
            )}
          </section>
        </div>
      )}

      {esSecretario && acta.estado === 'BORRADOR' && (
        <div className="zona-peligro">
          {confirmandoBorrado ? (
            <>
              <span>¿Seguro que quiere eliminar este borrador? No se puede deshacer.</span>
              <button className="secundario" onClick={() => setConfirmandoBorrado(false)}>Cancelar</button>
              <button className="peligro-relleno" onClick={eliminar}>Sí, eliminar</button>
            </>
          ) : (
            <button className="peligro" onClick={() => setConfirmandoBorrado(true)}>Eliminar borrador</button>
          )}
        </div>
      )}
    </section>
  )
}
