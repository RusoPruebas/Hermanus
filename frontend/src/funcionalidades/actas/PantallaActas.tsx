import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import {
  api,
  formatoFecha,
  mensajeError,
  NOMBRE_ESTADO_ACTA,
  type Membresia,
  type ResultadoActa,
  type TipoCabildo,
} from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alVerActa: (id: string) => void
  alRedactar: () => void
  alImportar: () => void
}

interface Filtros {
  texto: string
  tipo: string
  desde: string
  hasta: string
}

const SIN_FILTROS: Filtros = { texto: '', tipo: '', desde: '', hasta: '' }

/**
 * El backend marca las coincidencias con «comillas latinas» (no con HTML).
 * Aquí se convierten en <mark> de forma segura: React escapa todo el texto.
 */
export function Resaltado({ texto }: { texto: string }) {
  const partes: ReactNode[] = []
  const expresion = /«([^»]*)»/g
  let ultimo = 0
  let m: RegExpExecArray | null
  while ((m = expresion.exec(texto)) !== null) {
    partes.push(texto.slice(ultimo, m.index))
    partes.push(<mark key={m.index}>{m[1]}</mark>)
    ultimo = m.index + m[0].length
  }
  partes.push(texto.slice(ultimo))
  return <>{partes}</>
}

export function PastillaActa({ estado }: { estado: ResultadoActa['estado'] }) {
  const clase = {
    BORRADOR: 'pastilla-pendiente',
    PENDIENTE_FIRMA: 'pastilla-vencido',
    FIRMADA: 'pastilla-activo',
    HISTORICA: 'pastilla-baja',
  }[estado]
  return <span className={`pastilla ${clase}`}>{NOMBRE_ESTADO_ACTA[estado]}</span>
}

export function PantallaActas({ hermandad, alVerActa, alRedactar, alImportar }: Props) {
  const [tipos, setTipos] = useState<TipoCabildo[]>([])
  const [filtros, setFiltros] = useState<Filtros>(SIN_FILTROS)
  const [aplicados, setAplicados] = useState<Filtros>(SIN_FILTROS)
  const [resultados, setResultados] = useState<ResultadoActa[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const esSecretario = hermandad.rol === 'SECRETARIO'

  useEffect(() => {
    api.tiposCabildo(hermandad.slug).then(setTipos).catch(() => setTipos([]))
  }, [hermandad.slug])

  useEffect(() => {
    setResultados(null)
    api.buscarActas(hermandad.slug, aplicados)
      .then(setResultados)
      .catch((e) => setError(mensajeError(e, 'No se ha podido realizar la búsqueda.')))
  }, [hermandad.slug, aplicados])

  function buscar(evento: FormEvent) {
    evento.preventDefault()
    setError(null)
    setAplicados({ ...filtros, texto: filtros.texto.trim() })
  }

  function limpiar() {
    setFiltros(SIN_FILTROS)
    setAplicados(SIN_FILTROS)
  }

  const hayFiltros = Object.values(aplicados).some(Boolean)

  return (
    <>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">{hermandad.hermandad}</span>
          <h1>Actas</h1>
        </div>
        {esSecretario && (
          <div className="botones-ficha">
            <button className="secundario" onClick={alImportar}>Importar actas de Word</button>
            <button onClick={alRedactar}>+ Redactar acta</button>
          </div>
        )}
      </header>

      <form className="panel buscador-actas" onSubmit={buscar} role="search">
        <div className="campo-busqueda">
          <label htmlFor="texto-acta">Buscar en el texto de las actas</label>
          <input
            id="texto-acta"
            type="search"
            value={filtros.texto}
            onChange={(e) => setFiltros({ ...filtros, texto: e.target.value })}
            placeholder="Ejemplo: restauracion paso (con o sin tildes)"
          />
        </div>
        <div className="tres-columnas">
          <div>
            <label htmlFor="tipo-acta">Tipo de cabildo</label>
            <select id="tipo-acta" value={filtros.tipo} onChange={(e) => setFiltros({ ...filtros, tipo: e.target.value })}>
              <option value="">Todos</option>
              {tipos.map((t) => <option key={t.id} value={t.id}>{t.nombre}</option>)}
            </select>
          </div>
          <div>
            <label htmlFor="desde">Desde</label>
            <input id="desde" type="date" value={filtros.desde} onChange={(e) => setFiltros({ ...filtros, desde: e.target.value })} />
          </div>
          <div>
            <label htmlFor="hasta">Hasta</label>
            <input id="hasta" type="date" value={filtros.hasta} onChange={(e) => setFiltros({ ...filtros, hasta: e.target.value })} />
          </div>
        </div>
        <div className="acciones">
          {hayFiltros && <button type="button" className="secundario" onClick={limpiar}>Quitar filtros</button>}
          <button type="submit">Buscar</button>
        </div>
      </form>

      {error && <p className="aviso" role="alert">{error}</p>}
      {!resultados && !error && <p>Buscando…</p>}
      {resultados && (
        <p className="resumen" role="status">
          {resultados.length === 0
            ? 'No hay actas que coincidan con la búsqueda.'
            : `${resultados.length} ${resultados.length === 1 ? 'acta' : 'actas'}${aplicados.texto ? ', de la más a la menos relevante' : ', de la más reciente a la más antigua'}.`}
        </p>
      )}

      <ul className="resultados-actas">
        {resultados?.map((r) => (
          <li key={r.id}>
            <button className="tarjeta-acta" onClick={() => alVerActa(r.id)}>
              <div className="tarjeta-acta-cabecera">
                <span className="tarjeta-acta-fecha">{formatoFecha(r.fecha)}</span>
                <span className="tarjeta-acta-tipo">{r.tipo}{r.numero ? ` · Acta nº ${r.numero}` : ''}</span>
                <PastillaActa estado={r.estado} />
              </div>
              {r.titulo && <strong className="tarjeta-acta-titulo">{r.titulo}</strong>}
              {r.fragmento && (
                <p className="tarjeta-acta-fragmento">
                  <Resaltado texto={r.fragmento} />
                </p>
              )}
            </button>
          </li>
        ))}
      </ul>
    </>
  )
}
