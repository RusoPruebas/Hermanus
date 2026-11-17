import { useEffect, useState, type FormEvent } from 'react'
import {
  api,
  mensajeError,
  type AsistenteActa,
  type DatosActa,
  type Membresia,
  type PuntoActa,
  type TipoCabildo,
} from '../../api/cliente'

interface Props {
  hermandad: Membresia
  actaId?: string // sin id: acta nueva
  alGuardar: (id: string) => void
  alCancelar: () => void
}

const hoy = () => new Date().toLocaleDateString('sv-SE')
const vacioANulo = (v: string | null | undefined) => (v && v.trim() ? v.trim() : null)

export function PantallaRedactarActa({ hermandad, actaId, alGuardar, alCancelar }: Props) {
  const [tipos, setTipos] = useState<TipoCabildo[] | null>(null)
  const [cargando, setCargando] = useState(Boolean(actaId))
  const [version, setVersion] = useState<number | undefined>()
  const [tipoCabildoId, setTipoCabildoId] = useState('')
  const [titulo, setTitulo] = useState('')
  const [fecha, setFecha] = useState(hoy())
  const [horaInicio, setHoraInicio] = useState('')
  const [horaFin, setHoraFin] = useState('')
  const [lugar, setLugar] = useState('')
  const [convocatoria, setConvocatoria] = useState<'' | 'PRIMERA' | 'SEGUNDA'>('')
  const [numAsistentes, setNumAsistentes] = useState('')
  const [asistentes, setAsistentes] = useState<AsistenteActa[]>([{ nombre: '', cargo: 'Hermano Mayor' }, { nombre: '', cargo: 'Secretario' }])
  const [puntos, setPuntos] = useState<PuntoActa[]>([{ titulo: 'Lectura y aprobación, si procede, del acta anterior', desarrollo: '', acuerdo: '' }])
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  useEffect(() => {
    api.tiposCabildo(hermandad.slug).then((t) => setTipos(t.filter((x) => x.activo))).catch(() => setTipos([]))
    if (!actaId) return
    api.acta(hermandad.slug, actaId)
      .then((a) => {
        setVersion(a.version)
        setTipoCabildoId(a.tipoCabildoId)
        setTitulo(a.titulo ?? '')
        setFecha(a.fecha)
        setHoraInicio(a.horaInicio?.slice(0, 5) ?? '')
        setHoraFin(a.horaFin?.slice(0, 5) ?? '')
        setLugar(a.lugar ?? '')
        setConvocatoria(a.convocatoria ?? '')
        setNumAsistentes(a.numAsistentes?.toString() ?? '')
        setAsistentes(a.asistentes)
        setPuntos(a.puntos.length ? a.puntos : [{ titulo: '', desarrollo: '', acuerdo: '' }])
      })
      .catch((e) => setError(mensajeError(e, 'No se ha podido cargar el acta.')))
      .finally(() => setCargando(false))
  }, [hermandad.slug, actaId])

  // ---- Edición de las listas ----
  const cambiarAsistente = (i: number, cambio: Partial<AsistenteActa>) =>
    setAsistentes(asistentes.map((a, j) => (j === i ? { ...a, ...cambio } : a)))
  const cambiarPunto = (i: number, cambio: Partial<PuntoActa>) =>
    setPuntos(puntos.map((p, j) => (j === i ? { ...p, ...cambio } : p)))
  const moverPunto = (i: number, desplazamiento: number) => {
    const destino = i + desplazamiento
    if (destino < 0 || destino >= puntos.length) return
    const copia = [...puntos]
    ;[copia[i], copia[destino]] = [copia[destino], copia[i]]
    setPuntos(copia)
  }

  async function guardar(evento: FormEvent) {
    evento.preventDefault()
    setError(null)
    const puntosValidos = puntos.filter((p) => p.titulo.trim())
    if (!tipoCabildoId) {
      setError('Elija el tipo de cabildo.')
      return
    }
    setEnviando(true)
    const datos: DatosActa = {
      tipoCabildoId,
      titulo: vacioANulo(titulo),
      fecha,
      horaInicio: vacioANulo(horaInicio),
      horaFin: vacioANulo(horaFin),
      lugar: vacioANulo(lugar),
      convocatoria: convocatoria || null,
      numAsistentes: numAsistentes ? Number(numAsistentes) : null,
      asistentes: asistentes.filter((a) => a.nombre.trim()).map((a) => ({ ...a, nombre: a.nombre.trim(), cargo: vacioANulo(a.cargo) })),
      puntos: puntosValidos.map((p) => ({ titulo: p.titulo.trim(), desarrollo: vacioANulo(p.desarrollo), acuerdo: vacioANulo(p.acuerdo) })),
      version,
    }
    try {
      const guardada = actaId
        ? await api.modificarActa(hermandad.slug, actaId, datos)
        : await api.crearActa(hermandad.slug, datos)
      alGuardar(guardada.id)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido guardar el acta.'))
      setEnviando(false)
    }
  }

  if (cargando || !tipos) return <p>Cargando…</p>

  return (
    <section>
      <button className="enlace" onClick={alCancelar}>← Volver sin guardar</button>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">{actaId ? 'Editar borrador' : 'Nueva acta'}</span>
          <h1>Redactar acta</h1>
        </div>
      </header>

      {tipos.length === 0 && (
        <p className="aviso">La hermandad aún no tiene tipos de cabildo definidos. Pida al administrador que los configure.</p>
      )}

      <form className="formulario-edicion" onSubmit={guardar} noValidate>
        <fieldset className="tarjeta-ficha">
          <legend>Cabildo</legend>
          <div className="dos-columnas">
            <div>
              <label htmlFor="tipo">Tipo de cabildo</label>
              <select id="tipo" value={tipoCabildoId} onChange={(e) => setTipoCabildoId(e.target.value)} required>
                <option value="">Elija…</option>
                {tipos.map((t) => <option key={t.id} value={t.id}>{t.nombre}</option>)}
              </select>
            </div>
            <div>
              <label htmlFor="titulo">Título <span className="opcional">(opcional)</span></label>
              <input id="titulo" value={titulo} onChange={(e) => setTitulo(e.target.value)} placeholder="Ejemplo: Cabildo de cuentas" />
            </div>
          </div>
          <div className="tres-columnas">
            <div>
              <label htmlFor="fecha">Fecha</label>
              <input id="fecha" type="date" value={fecha} onChange={(e) => setFecha(e.target.value)} required />
            </div>
            <div>
              <label htmlFor="inicio">Hora de inicio <span className="opcional">(opcional)</span></label>
              <input id="inicio" type="time" value={horaInicio} onChange={(e) => setHoraInicio(e.target.value)} />
            </div>
            <div>
              <label htmlFor="fin">Hora de fin <span className="opcional">(opcional)</span></label>
              <input id="fin" type="time" value={horaFin} onChange={(e) => setHoraFin(e.target.value)} />
            </div>
          </div>
          <div className="tres-columnas">
            <div>
              <label htmlFor="lugar">Lugar <span className="opcional">(opcional)</span></label>
              <input id="lugar" value={lugar} onChange={(e) => setLugar(e.target.value)} placeholder="la Casa Hermandad" />
            </div>
            <div>
              <label htmlFor="convocatoria">Convocatoria <span className="opcional">(opcional)</span></label>
              <select id="convocatoria" value={convocatoria} onChange={(e) => setConvocatoria(e.target.value as '' | 'PRIMERA' | 'SEGUNDA')}>
                <option value="">Sin indicar</option>
                <option value="PRIMERA">Primera</option>
                <option value="SEGUNDA">Segunda</option>
              </select>
            </div>
            <div>
              <label htmlFor="num">Nº de asistentes <span className="opcional">(opcional)</span></label>
              <input id="num" type="number" min={0} value={numAsistentes} onChange={(e) => setNumAsistentes(e.target.value)} />
            </div>
          </div>
        </fieldset>

        <fieldset className="tarjeta-ficha">
          <legend>Asistentes</legend>
          <p className="ayuda">Los que tengan el cargo de Hermano Mayor y Secretario aparecerán en las firmas del PDF.</p>
          {asistentes.map((a, i) => (
            <div key={i} className="fila-lista">
              <div>
                <label htmlFor={`asistente-${i}`}>Nombre</label>
                <input id={`asistente-${i}`} value={a.nombre} onChange={(e) => cambiarAsistente(i, { nombre: e.target.value })} />
              </div>
              <div>
                <label htmlFor={`cargo-${i}`}>Cargo <span className="opcional">(opcional)</span></label>
                <input id={`cargo-${i}`} value={a.cargo ?? ''} onChange={(e) => cambiarAsistente(i, { cargo: e.target.value })} />
              </div>
              <button type="button" className="enlace quitar" onClick={() => setAsistentes(asistentes.filter((_, j) => j !== i))} aria-label={`Quitar asistente ${i + 1}`}>
                Quitar
              </button>
            </div>
          ))}
          <button type="button" className="secundario" onClick={() => setAsistentes([...asistentes, { nombre: '', cargo: '' }])}>+ Añadir asistente</button>
        </fieldset>

        <fieldset className="tarjeta-ficha">
          <legend>Orden del día</legend>
          {puntos.map((p, i) => (
            <div key={i} className="punto-edicion">
              <div className="punto-edicion-cabecera">
                <strong>Punto {i + 1}</strong>
                <div>
                  <button type="button" className="pequeno" onClick={() => moverPunto(i, -1)} disabled={i === 0} aria-label={`Subir punto ${i + 1}`}>↑</button>
                  <button type="button" className="pequeno" onClick={() => moverPunto(i, 1)} disabled={i === puntos.length - 1} aria-label={`Bajar punto ${i + 1}`}>↓</button>
                  <button type="button" className="enlace" onClick={() => setPuntos(puntos.filter((_, j) => j !== i))}>Quitar</button>
                </div>
              </div>
              <label htmlFor={`punto-${i}`}>Asunto</label>
              <input id={`punto-${i}`} value={p.titulo} onChange={(e) => cambiarPunto(i, { titulo: e.target.value })} />
              <label htmlFor={`desarrollo-${i}`}>Desarrollo <span className="opcional">(opcional)</span></label>
              <textarea id={`desarrollo-${i}`} rows={4} value={p.desarrollo ?? ''} onChange={(e) => cambiarPunto(i, { desarrollo: e.target.value })} />
              <label htmlFor={`acuerdo-${i}`}>Acuerdo <span className="opcional">(opcional)</span></label>
              <textarea id={`acuerdo-${i}`} rows={2} value={p.acuerdo ?? ''} onChange={(e) => cambiarPunto(i, { acuerdo: e.target.value })} />
            </div>
          ))}
          <button type="button" className="secundario" onClick={() => setPuntos([...puntos, { titulo: '', desarrollo: '', acuerdo: '' }])}>+ Añadir punto</button>
        </fieldset>

        {error && <p className="aviso" role="alert">{error}</p>}
        <div className="acciones">
          <button type="button" className="secundario" onClick={alCancelar}>Cancelar</button>
          <button type="submit" disabled={enviando}>{enviando ? 'Guardando…' : 'Guardar borrador'}</button>
        </div>
      </form>
    </section>
  )
}
