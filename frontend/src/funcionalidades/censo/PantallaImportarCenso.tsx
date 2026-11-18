import { useMemo, useState } from 'react'
import {
  api,
  formatoFecha,
  mensajeError,
  type AnalisisCenso,
  type CampoDestino,
  type InformeImportacion,
  type Membresia,
} from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alTerminar: () => void
}

type Paso =
  | { tipo: 'subir' }
  | { tipo: 'columnas'; fichero: File; analisis: AnalisisCenso }
  | { tipo: 'informe'; fichero: File; analisis: AnalisisCenso; informe: InformeImportacion }
  | { tipo: 'hecho'; importados: number }

/** Columna del fichero → campo de Hermanus ('' = no se importa). */
type Asignacion = Record<number, CampoDestino | ''>

type FiltroInforme = 'TODAS' | 'ERROR' | 'AVISO'

const PASOS = ['Elegir el fichero', 'Revisar las columnas', 'Comprobar e importar']

export function PantallaImportarCenso({ hermandad, alTerminar }: Props) {
  const [paso, setPaso] = useState<Paso>({ tipo: 'subir' })
  const [asignacion, setAsignacion] = useState<Asignacion>({})
  const [mayusculas, setMayusculas] = useState(false)
  const [filtro, setFiltro] = useState<FiltroInforme>('TODAS')
  const [trabajando, setTrabajando] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  // ---- Paso 1: subir ----

  async function analizar(ficheros: FileList | null) {
    const fichero = ficheros?.[0]
    if (!fichero) return
    setTrabajando('Leyendo el fichero…')
    setError(null)
    try {
      const analisis = await api.analizarCenso(hermandad.slug, fichero)
      const inicial: Asignacion = {}
      analisis.columnas.forEach((c) => (inicial[c.indice] = ''))
      Object.entries(analisis.propuesta).forEach(([campo, columna]) => (inicial[columna!] = campo as CampoDestino))
      setAsignacion(inicial)
      setMayusculas(pareceTodoMayusculas(analisis))
      setPaso({ tipo: 'columnas', fichero, analisis })
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido leer el fichero.'))
    } finally {
      setTrabajando(null)
    }
  }

  // ---- Paso 2: columnas ----

  const camposUsados = useMemo(() => new Set(Object.values(asignacion).filter(Boolean)), [asignacion])

  const problemasMapeo = useMemo(() => {
    const problemas: string[] = []
    if (!camposUsados.has('NOMBRE')) problemas.push('Falta indicar qué columna es el nombre.')
    if (!camposUsados.has('APELLIDOS') && !camposUsados.has('APELLIDO1'))
      problemas.push('Falta indicar qué columna tiene los apellidos.')
    if (camposUsados.has('APELLIDOS') && camposUsados.has('APELLIDO1'))
      problemas.push('Elija «Apellidos (juntos)» o «Primer apellido», pero no los dos.')
    if (!camposUsados.has('FECHA_ALTA')) problemas.push('Falta indicar qué columna es la fecha de alta.')
    return problemas
  }, [camposUsados])

  async function validar() {
    if (paso.tipo !== 'columnas' && paso.tipo !== 'informe') return
    const mapeo: Partial<Record<CampoDestino, number>> = {}
    Object.entries(asignacion).forEach(([columna, campo]) => campo && (mapeo[campo] = Number(columna)))
    setTrabajando('Comprobando todas las filas…')
    setError(null)
    try {
      const informe = await api.validarCenso(hermandad.slug, paso.fichero, mapeo, mayusculas)
      setFiltro('TODAS')
      setPaso({ tipo: 'informe', fichero: paso.fichero, analisis: paso.analisis, informe })
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido comprobar el fichero.'))
    } finally {
      setTrabajando(null)
    }
  }

  // ---- Paso 3: informe ----

  async function volverAColumnas() {
    if (paso.tipo !== 'informe') return
    // Esa comprobación ya no sirve: se descarta para no dejar datos guardados.
    api.cancelarImportacion(hermandad.slug, paso.informe.id).catch(() => undefined)
    setPaso({ tipo: 'columnas', fichero: paso.fichero, analisis: paso.analisis })
  }

  async function cancelar() {
    if (paso.tipo === 'informe') {
      await api.cancelarImportacion(hermandad.slug, paso.informe.id).catch(() => undefined)
    }
    alTerminar()
  }

  async function importar() {
    if (paso.tipo !== 'informe') return
    setTrabajando('Dando de alta a los hermanos…')
    setError(null)
    try {
      const r = await api.confirmarImportacion(hermandad.slug, paso.informe.id)
      setPaso({ tipo: 'hecho', importados: r.importados })
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido completar la importación.'))
    } finally {
      setTrabajando(null)
    }
  }

  const numeroPaso = paso.tipo === 'subir' ? 0 : paso.tipo === 'columnas' ? 1 : 2

  return (
    <section>
      <button className="enlace" onClick={cancelar}>← Volver al censo</button>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">Censo</span>
          <h1>Importar hermanos</h1>
        </div>
      </header>

      {paso.tipo !== 'hecho' && (
        <ol className="pasos" aria-label="Pasos de la importación">
          {PASOS.map((texto, i) => (
            <li key={texto} className={i === numeroPaso ? 'paso-actual' : i < numeroPaso ? 'paso-hecho' : undefined}
              aria-current={i === numeroPaso ? 'step' : undefined}>
              <span className="paso-numero">{i < numeroPaso ? '✓' : i + 1}</span>
              {texto}
            </li>
          ))}
        </ol>
      )}

      {error && <p className="aviso" role="alert">{error}</p>}
      {trabajando && <p className="trabajando" role="status">{trabajando}</p>}

      {paso.tipo === 'subir' && (
        <div className="panel">
          <p>
            Elija el fichero con la lista de hermanos: la base de datos de <strong>Access (.mdb o .accdb)</strong> del
            programa antiguo, un <strong>Excel (.xlsx)</strong> o un <strong>CSV</strong>.
          </p>
          <p className="ayuda">
            En un Excel o CSV, la primera fila debe tener los nombres de las columnas. Si la base de datos de Access
            tiene contraseña, quítesela antes o exporte la tabla de hermanos a Excel.
            Nada se guarda hasta que usted lo confirme en el último paso.
          </p>
          <label htmlFor="fichero-censo" className="boton-fichero">Elegir el fichero</label>
          <input
            id="fichero-censo"
            type="file"
            accept=".mdb,.accdb,.xlsx,.xls,.csv,.txt"
            className="solo-lectores"
            disabled={trabajando !== null}
            onChange={(e) => { analizar(e.target.files); e.target.value = '' }}
          />
        </div>
      )}

      {paso.tipo === 'columnas' && (
        <>
          <div className="panel">
            <p>
              <strong>{paso.analisis.nombreFichero}</strong>: {paso.analisis.totalFilas} {paso.analisis.formato === 'ACCESS' ? 'hermanos' : 'filas'}.
              Indique qué dato contiene cada columna. Ya hemos propuesto lo que hemos reconocido; revíselo.
            </p>
            {paso.analisis.avisos.map((a) => <p key={a} className="aviso aviso-compacto">{a}</p>)}

            <div className="tabla-desplazable">
              <table className="tabla-columnas">
                <thead>
                  <tr>
                    <th scope="col">Columna del fichero</th>
                    <th scope="col">Ejemplos</th>
                    <th scope="col">Se guarda como</th>
                  </tr>
                </thead>
                <tbody>
                  {paso.analisis.columnas.map((c) => (
                    <tr key={c.indice} className={asignacion[c.indice] ? undefined : 'columna-ignorada'}>
                      <td className="nombre-hermano">{c.nombre}</td>
                      <td className="ejemplos">{c.ejemplos.length ? c.ejemplos.join(' · ') : <em>vacía</em>}</td>
                      <td>
                        <label htmlFor={`campo-${c.indice}`} className="solo-lectores">Dato de la columna {c.nombre}</label>
                        <select
                          id={`campo-${c.indice}`}
                          value={asignacion[c.indice] ?? ''}
                          onChange={(e) => setAsignacion({ ...asignacion, [c.indice]: e.target.value as CampoDestino | '' })}
                        >
                          <option value="">— No importar —</option>
                          {paso.analisis.campos.map((campo) => (
                            <option key={campo.campo} value={campo.campo}
                              disabled={camposUsados.has(campo.campo) && asignacion[c.indice] !== campo.campo}>
                              {campo.etiqueta}
                            </option>
                          ))}
                        </select>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <label className="casilla casilla-opcion">
              <input type="checkbox" checked={mayusculas} onChange={(e) => setMayusculas(e.target.checked)} />
              Los nombres están en MAYÚSCULAS: escribirlos como «José María Martín de la Rosa»
            </label>
          </div>

          <div className="acciones">
            {problemasMapeo.length > 0 && <span className="error">{problemasMapeo[0]}</span>}
            <button className="secundario" onClick={() => setPaso({ tipo: 'subir' })}>Elegir otro fichero</button>
            <button onClick={validar} disabled={problemasMapeo.length > 0 || trabajando !== null}>
              Comprobar las filas
            </button>
          </div>
        </>
      )}

      {paso.tipo === 'informe' && (
        <Informe
          informe={paso.informe}
          filtro={filtro}
          alFiltrar={setFiltro}
          ocupado={trabajando !== null}
          alVolver={volverAColumnas}
          alCancelar={cancelar}
          alImportar={importar}
        />
      )}

      {paso.tipo === 'hecho' && (
        <div className="exito" role="status">
          Se han dado de alta {paso.importados} {paso.importados === 1 ? 'hermano' : 'hermanos'}.
          Su número de hermano se ha calculado por antigüedad.{' '}
          <button className="enlace" onClick={alTerminar}>Ir al censo</button>
        </div>
      )}
    </section>
  )
}

interface PropsInforme {
  informe: InformeImportacion
  filtro: FiltroInforme
  alFiltrar: (f: FiltroInforme) => void
  ocupado: boolean
  alVolver: () => void
  alCancelar: () => void
  alImportar: () => void
}

function Informe({ informe, filtro, alFiltrar, ocupado, alVolver, alCancelar, alImportar }: PropsInforme) {
  const importables = informe.validas + informe.avisos
  const visibles = informe.filas.filter((f) => filtro === 'TODAS' || f.resultado === filtro)

  return (
    <>
      <div className="tarjetas-resumen">
        <div className="tarjeta-resumen">
          <span>Filas en el fichero</span>
          <strong>{informe.total}</strong>
        </div>
        <div className="tarjeta-resumen tarjeta-bien">
          <span>Se importarán</span>
          <strong>{importables}</strong>
        </div>
        <div className="tarjeta-resumen tarjeta-aviso">
          <span>Con avisos</span>
          <strong>{informe.avisos}</strong>
        </div>
        <div className="tarjeta-resumen tarjeta-error">
          <span>Con errores</span>
          <strong>{informe.errores}</strong>
        </div>
      </div>

      {informe.filas.length === 0 ? (
        <p className="exito">Todas las filas están correctas.</p>
      ) : (
        <section className="panel">
          <div className="panel-filtros">
            <p className="ayuda ayuda-informe">
              Las filas con <strong>errores</strong> no se importarán: corríjalas en el fichero y vuelva a subirlo,
              o dé de alta a esos hermanos a mano. Las filas con <strong>avisos</strong> sí se importan, pero conviene revisarlas después.
            </p>
            <div className="segmentado" role="group" aria-label="Filtrar filas">
              {([['TODAS', 'Todas'], ['ERROR', `Errores (${informe.errores})`], ['AVISO', `Avisos (${informe.avisos})`]] as const).map(([id, texto]) => (
                <button key={id} aria-pressed={filtro === id} className={filtro === id ? 'segmento-activo' : ''} onClick={() => alFiltrar(id)}>
                  {texto}
                </button>
              ))}
            </div>
          </div>

          <div className="tabla-desplazable">
            <table>
              <thead>
                <tr>
                  <th scope="col">Fila</th>
                  <th scope="col">Hermano</th>
                  <th scope="col">Fecha de alta</th>
                  <th scope="col">Qué hay que revisar</th>
                </tr>
              </thead>
              <tbody>
                {visibles.map((f) => (
                  <tr key={f.fila}>
                    <td>{f.fila}</td>
                    <td className="nombre-hermano">
                      {[f.nombre, f.apellidos].filter(Boolean).join(' ') || <em>sin nombre</em>}
                    </td>
                    <td>{formatoFecha(f.fechaAlta)}</td>
                    <td>
                      <ul className="incidencias">
                        {f.incidencias.map((i, k) => (
                          <li key={k}>
                            <span className={`pastilla ${i.nivel === 'ERROR' ? 'pastilla-vencido' : 'pastilla-pendiente'}`}>
                              {i.nivel === 'ERROR' ? 'Error' : 'Aviso'}
                            </span>{' '}
                            {i.mensaje}
                          </li>
                        ))}
                      </ul>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <div className="acciones">
        <button className="secundario" onClick={alVolver} disabled={ocupado}>Cambiar las columnas</button>
        <button className="secundario" onClick={alCancelar} disabled={ocupado}>Cancelar</button>
        <button onClick={alImportar} disabled={importables === 0 || ocupado}>
          Importar {importables} {importables === 1 ? 'hermano' : 'hermanos'}
        </button>
      </div>
    </>
  )
}

/** Si casi todos los ejemplos de texto están en mayúsculas, se propone convertirlos. */
function pareceTodoMayusculas(analisis: AnalisisCenso): boolean {
  const textos = analisis.columnas.flatMap((c) => c.ejemplos).filter((e) => /\p{L}{3,}/u.test(e))
  if (textos.length === 0) return false
  const enMayusculas = textos.filter((t) => t === t.toUpperCase()).length
  return enMayusculas / textos.length >= 0.8
}
