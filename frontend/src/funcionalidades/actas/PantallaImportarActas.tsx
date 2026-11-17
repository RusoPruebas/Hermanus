import { useEffect, useState } from 'react'
import { api, mensajeError, type AnalisisDocx, type Membresia, type TipoCabildo } from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alTerminar: () => void
}

/** Una fila de la revisión: lo detectado, editable por el secretario. */
interface Revision {
  analisis: AnalisisDocx
  incluir: boolean
  titulo: string
  fecha: string
  tipoCabildoId: string
}

export function PantallaImportarActas({ hermandad, alTerminar }: Props) {
  const [tipos, setTipos] = useState<TipoCabildo[]>([])
  const [revisiones, setRevisiones] = useState<Revision[] | null>(null)
  const [analizando, setAnalizando] = useState(false)
  const [importando, setImportando] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [resultado, setResultado] = useState<string | null>(null)

  useEffect(() => {
    api.tiposCabildo(hermandad.slug).then((t) => setTipos(t.filter((x) => x.activo))).catch(() => setTipos([]))
  }, [hermandad.slug])

  async function analizar(ficheros: FileList | null) {
    if (!ficheros || ficheros.length === 0) return
    setAnalizando(true)
    setError(null)
    setResultado(null)
    try {
      const analisis = await api.analizarDocx(hermandad.slug, Array.from(ficheros))
      setRevisiones(analisis.map((a) => ({
        analisis: a,
        incluir: !a.error,
        titulo: a.titulo ?? '',
        fecha: a.fecha ?? '',
        tipoCabildoId: a.tipoCabildoId ?? '',
      })))
    } catch (e) {
      setError(mensajeError(e, 'No se han podido analizar los documentos.'))
    } finally {
      setAnalizando(false)
    }
  }

  const cambiar = (i: number, cambio: Partial<Revision>) =>
    setRevisiones((rs) => rs!.map((r, j) => (j === i ? { ...r, ...cambio } : r)))

  const seleccionadas = (revisiones ?? []).filter((r) => r.incluir && !r.analisis.error)
  const incompletas = seleccionadas.filter((r) => !r.fecha || !r.tipoCabildoId)

  async function importar() {
    setImportando(true)
    setError(null)
    try {
      const r = await api.importarActas(hermandad.slug, seleccionadas.map((s) => ({
        tipoCabildoId: s.tipoCabildoId,
        titulo: s.titulo.trim() || null,
        fecha: s.fecha,
        texto: s.analisis.texto!,
      })))
      setResultado(`Se han importado ${r.importadas} actas. Ya aparecen en el buscador.`)
      setRevisiones(null)
    } catch (e) {
      setError(mensajeError(e, 'No se han podido importar las actas.'))
    } finally {
      setImportando(false)
    }
  }

  return (
    <section>
      <button className="enlace" onClick={alTerminar}>← Volver a actas</button>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">Actas antiguas</span>
          <h1>Importar desde Word</h1>
        </div>
      </header>

      {resultado && (
        <div className="exito" role="status">
          {resultado} <button className="enlace" onClick={alTerminar}>Ir al buscador</button>
        </div>
      )}

      <div className="panel">
        <p>Elija uno o varios documentos de Word (<strong>.docx</strong>). Se leerá su texto y se intentará reconocer la fecha y el tipo de cabildo. Después podrá revisarlo todo antes de importar.</p>
        <label htmlFor="documentos" className="boton-fichero">
          {analizando ? 'Leyendo los documentos…' : 'Elegir documentos de Word'}
        </label>
        <input
          id="documentos"
          type="file"
          accept=".docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
          multiple
          className="solo-lectores"
          onChange={(e) => { analizar(e.target.files); e.target.value = '' }}
          disabled={analizando}
        />
      </div>

      {error && <p className="aviso" role="alert">{error}</p>}

      {revisiones && (
        <>
          <h2 className="titulo-revision">Revise los datos de cada acta</h2>
          <div className="lista-revision">
            {revisiones.map((r, i) => (
              <article key={i} className={`tarjeta-ficha revision ${r.analisis.error ? 'revision-error' : ''}`}>
                <div className="revision-cabecera">
                  <strong>{r.analisis.nombreFichero}</strong>
                  {!r.analisis.error && (
                    <label className="casilla">
                      <input type="checkbox" checked={r.incluir} onChange={(e) => cambiar(i, { incluir: e.target.checked })} />
                      Importar
                    </label>
                  )}
                </div>

                {r.analisis.error ? (
                  <p className="error">{r.analisis.error}</p>
                ) : (
                  <>
                    {r.analisis.avisos.map((a, k) => <p key={k} className="aviso aviso-compacto">{a}</p>)}
                    <div className="tres-columnas">
                      <div>
                        <label htmlFor={`titulo-${i}`}>Título</label>
                        <input id={`titulo-${i}`} value={r.titulo} onChange={(e) => cambiar(i, { titulo: e.target.value })} />
                      </div>
                      <div>
                        <label htmlFor={`fecha-${i}`}>Fecha del cabildo</label>
                        <input id={`fecha-${i}`} type="date" value={r.fecha} onChange={(e) => cambiar(i, { fecha: e.target.value })}
                          className={r.incluir && !r.fecha ? 'campo-erroneo' : undefined} />
                      </div>
                      <div>
                        <label htmlFor={`tipo-${i}`}>Tipo de cabildo</label>
                        <select id={`tipo-${i}`} value={r.tipoCabildoId} onChange={(e) => cambiar(i, { tipoCabildoId: e.target.value })}
                          className={r.incluir && !r.tipoCabildoId ? 'campo-erroneo' : undefined}>
                          <option value="">Elija…</option>
                          {tipos.map((t) => <option key={t.id} value={t.id}>{t.nombre}</option>)}
                        </select>
                      </div>
                    </div>
                    <details className="extracto">
                      <summary>Ver el principio del texto</summary>
                      <p>{r.analisis.extracto}</p>
                    </details>
                  </>
                )}
              </article>
            ))}
          </div>

          <div className="acciones">
            {incompletas.length > 0 && (
              <span className="error">Falta la fecha o el tipo en {incompletas.length} {incompletas.length === 1 ? 'acta' : 'actas'}.</span>
            )}
            <button className="secundario" onClick={() => setRevisiones(null)}>Descartar</button>
            <button onClick={importar} disabled={seleccionadas.length === 0 || incompletas.length > 0 || importando}>
              {importando ? 'Importando…' : `Importar ${seleccionadas.length} ${seleccionadas.length === 1 ? 'acta' : 'actas'}`}
            </button>
          </div>
        </>
      )}
    </section>
  )
}
