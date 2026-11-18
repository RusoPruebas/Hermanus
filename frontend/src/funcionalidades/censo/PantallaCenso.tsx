import { useEffect, useMemo, useState } from 'react'
import { api, ErrorApi, formatoFecha, type HermanoResumen, type Membresia } from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alVerFicha: (id: string) => void
  alNuevo: () => void
  alImportar: () => void
}

type Filtro = 'ACTIVOS' | 'BAJAS' | 'TODOS'

const FILTROS: { id: Filtro; texto: string }[] = [
  { id: 'ACTIVOS', texto: 'Activos' },
  { id: 'BAJAS', texto: 'Bajas' },
  { id: 'TODOS', texto: 'Todos' },
]

// "García" y "garcia" deben coincidir: muchos usuarios no escriben tildes.
function normalizar(texto: string): string {
  return texto.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()
}

export function PantallaCenso({ hermandad, alVerFicha, alNuevo, alImportar }: Props) {
  const [hermanos, setHermanos] = useState<HermanoResumen[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busqueda, setBusqueda] = useState('')
  const [filtro, setFiltro] = useState<Filtro>('ACTIVOS')

  useEffect(() => {
    let vigente = true
    setHermanos(null)
    setError(null)
    api
      .censo(hermandad.slug)
      .then((datos) => vigente && setHermanos(datos))
      .catch((e) => {
        if (!vigente) return
        setError(
          e instanceof ErrorApi && e.estado === 403
            ? 'Su cargo en esta hermandad no tiene acceso al censo.'
            : 'No se ha podido cargar el censo.',
        )
      })
    return () => {
      vigente = false
    }
  }, [hermandad.slug])

  const visibles = useMemo(() => {
    const termino = normalizar(busqueda.trim())
    return (hermanos ?? []).filter(
      (h) =>
        (filtro === 'TODOS' || (filtro === 'ACTIVOS' ? h.estado === 'ACTIVO' : h.estado === 'BAJA')) &&
        (termino === '' || normalizar(h.nombreCompleto).includes(termino)),
    )
  }, [hermanos, busqueda, filtro])

  const resumen = useMemo(() => {
    const activos = (hermanos ?? []).filter((h) => h.estado === 'ACTIVO')
    const media = activos.length
      ? Math.round(activos.reduce((suma, h) => suma + h.aniosAntiguedad, 0) / activos.length)
      : 0
    return { activos: activos.length, bajas: (hermanos?.length ?? 0) - activos.length, media }
  }, [hermanos])

  return (
    <>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">{hermandad.hermandad}</span>
          <h1>Censo de hermanos</h1>
        </div>
        {hermandad.rol === 'SECRETARIO' && (
          <div className="botones-cabecera">
            <button className="secundario" onClick={alImportar}>Importar hermanos</button>
            <button onClick={alNuevo}>+ Nuevo hermano</button>
          </div>
        )}
      </header>

      {error && (
        <p className="aviso" role="alert">
          {error}
        </p>
      )}
      {!error && !hermanos && <p>Cargando el censo…</p>}

      {hermanos && (
        <>
          <div className="tarjetas-resumen">
            <div className="tarjeta-resumen">
              <span>Hermanos activos</span>
              <strong>{resumen.activos}</strong>
            </div>
            <div className="tarjeta-resumen">
              <span>Bajas registradas</span>
              <strong>{resumen.bajas}</strong>
            </div>
            <div className="tarjeta-resumen">
              <span>Antigüedad media</span>
              <strong>{resumen.media} años</strong>
            </div>
          </div>

          <section className="panel">
            <div className="panel-filtros">
              <div className="campo-busqueda">
                <label htmlFor="buscar">Buscar hermano</label>
                <input
                  id="buscar"
                  type="search"
                  value={busqueda}
                  onChange={(e) => setBusqueda(e.target.value)}
                  placeholder="Nombre o apellidos, con o sin tildes"
                />
              </div>
              <div className="segmentado" role="group" aria-label="Filtrar por estado">
                {FILTROS.map((f) => (
                  <button
                    key={f.id}
                    aria-pressed={filtro === f.id}
                    className={filtro === f.id ? 'segmento-activo' : ''}
                    onClick={() => setFiltro(f.id)}
                  >
                    {f.texto}
                  </button>
                ))}
              </div>
            </div>

            <div className="tabla-desplazable">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Nº</th>
                    <th scope="col">Hermano</th>
                    <th scope="col">Fecha de alta</th>
                    <th scope="col">Antigüedad</th>
                    <th scope="col">Estado</th>
                    <th scope="col"><span className="solo-lectores">Acciones</span></th>
                  </tr>
                </thead>
                <tbody>
                  {visibles.map((h) => (
                    <tr key={h.id} className={h.estado === 'BAJA' ? 'baja' : undefined}>
                      <td className="numero">{h.numeroHermano ?? '—'}</td>
                      <td className="nombre-hermano">{h.nombreCompleto}</td>
                      <td>{formatoFecha(h.fechaAlta)}</td>
                      <td>{h.estado === 'ACTIVO' ? `${h.aniosAntiguedad} años` : '—'}</td>
                      <td>
                        <span className={`pastilla ${h.estado === 'ACTIVO' ? 'pastilla-activo' : 'pastilla-baja'}`}>
                          {h.estado === 'ACTIVO' ? 'Activo' : 'Baja'}
                        </span>
                      </td>
                      <td className="derecha">
                        <button className="enlace" onClick={() => alVerFicha(h.id)}>Ver ficha</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {visibles.length === 0 && <p className="sin-resultados">No hay hermanos que coincidan con la búsqueda.</p>}
          </section>
        </>
      )}
    </>
  )
}
