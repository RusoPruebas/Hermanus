import { useEffect, useMemo, useState } from 'react'
import { api, ErrorApi, type HermanoResumen, type Membresia } from '../../api/cliente'

interface Props {
  hermandad: Membresia
}

// "García" y "garcia" deben coincidir: muchos usuarios no escriben tildes.
function normalizar(texto: string): string {
  return texto.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()
}

// La API envía fechas sin hora ("1968-03-01"). Se formatean a mano para no
// pasar por Date, que las interpreta en UTC y puede mostrar el día anterior.
function formatoFecha(fechaIso: string): string {
  const [anio, mes, dia] = fechaIso.split('-')
  return `${dia}/${mes}/${anio}`
}

export function PantallaCenso({ hermandad }: Props) {
  const [hermanos, setHermanos] = useState<HermanoResumen[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busqueda, setBusqueda] = useState('')
  const [verBajas, setVerBajas] = useState(false)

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
        (verBajas || h.estado === 'ACTIVO') &&
        (termino === '' || normalizar(h.nombreCompleto).includes(termino)),
    )
  }, [hermanos, busqueda, verBajas])

  if (error) {
    return (
      <p className="aviso" role="alert">
        {error}
      </p>
    )
  }
  if (!hermanos) {
    return <p>Cargando el censo…</p>
  }

  const activos = hermanos.filter((h) => h.estado === 'ACTIVO').length

  return (
    <section>
      <h2>Censo de hermanos</h2>
      <p className="resumen">
        {activos} hermanos activos · {hermanos.length - activos} bajas
      </p>

      <div className="filtros">
        <label htmlFor="buscar">Buscar por nombre o apellidos</label>
        <input
          id="buscar"
          type="search"
          value={busqueda}
          onChange={(e) => setBusqueda(e.target.value)}
          placeholder="Ejemplo: garcia"
        />
        <label className="casilla">
          <input
            type="checkbox"
            checked={verBajas}
            onChange={(e) => setVerBajas(e.target.checked)}
          />
          Mostrar también las bajas
        </label>
      </div>

      <table>
        <thead>
          <tr>
            <th scope="col">Nº</th>
            <th scope="col">Apellidos y nombre</th>
            <th scope="col">Fecha de alta</th>
            <th scope="col">Antigüedad</th>
            <th scope="col">Estado</th>
          </tr>
        </thead>
        <tbody>
          {visibles.map((h) => (
            <tr key={h.numeroRegistro} className={h.estado === 'BAJA' ? 'baja' : undefined}>
              <td className="numero">{h.numeroHermano ?? '—'}</td>
              <td>{h.nombreCompleto}</td>
              <td>{formatoFecha(h.fechaAlta)}</td>
              <td>{h.aniosAntiguedad} años</td>
              <td>{h.estado === 'ACTIVO' ? 'Activo' : 'Baja'}</td>
            </tr>
          ))}
        </tbody>
      </table>

      {visibles.length === 0 && <p>No hay hermanos que coincidan con la búsqueda.</p>}
    </section>
  )
}
