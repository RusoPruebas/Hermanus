import { useEffect, useState, type FormEvent } from 'react'
import {
  api,
  formatoFecha,
  mensajeError,
  NOMBRE_MOTIVO,
  type Ficha,
  type Membresia,
  type MotivoBaja,
  puedeVerCuotas,
} from '../../api/cliente'
import { TarjetaCuotas } from '../cuotas/TarjetaCuotas'

interface Props {
  hermandad: Membresia
  hermanoId: string
  alVolver: () => void
  alEditar: () => void
}

const hoy = () => new Date().toLocaleDateString('sv-SE') // AAAA-MM-DD en hora local

export function PantallaFicha({ hermandad, hermanoId, alVolver, alEditar }: Props) {
  const [ficha, setFicha] = useState<Ficha | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [dniCompleto, setDniCompleto] = useState<string | null>(null)
  const [mostrandoBaja, setMostrandoBaja] = useState(false)

  const puedeVerDni = hermandad.rol === 'HERMANO_MAYOR' || hermandad.rol === 'SECRETARIO'
  const puedeGestionar = hermandad.rol === 'SECRETARIO'

  useEffect(() => {
    let vigente = true
    api
      .ficha(hermandad.slug, hermanoId)
      .then((datos) => vigente && setFicha(datos))
      .catch((e) => vigente && setError(mensajeError(e, 'No se ha podido cargar la ficha.')))
    return () => {
      vigente = false
    }
  }, [hermandad.slug, hermanoId])

  async function alternarDni() {
    if (dniCompleto) {
      setDniCompleto(null)
      return
    }
    try {
      const { dni } = await api.verDni(hermandad.slug, hermanoId)
      setDniCompleto(dni)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido consultar el DNI.'))
    }
  }

  if (error && !ficha) {
    return (
      <section>
        <button className="enlace" onClick={alVolver}>← Volver al censo</button>
        <p className="aviso" role="alert">{error}</p>
      </section>
    )
  }
  if (!ficha) {
    return <p>Cargando la ficha…</p>
  }

  const nombreCompleto = [ficha.nombre, ficha.apellido1, ficha.apellido2].filter(Boolean).join(' ')
  const direccion = ficha.direccion
    ? [ficha.direccion.calle, [ficha.direccion.codigoPostal, ficha.direccion.localidad].filter(Boolean).join(' '), ficha.direccion.provincia]
        .filter(Boolean)
        .join(' · ')
    : null

  return (
    <section className="ficha">
      <button className="enlace" onClick={alVolver}>← Volver al censo</button>

      <header className="tarjeta-ficha cabecera-ficha">
        <div className={`insignia ${ficha.estado === 'BAJA' ? 'insignia-baja' : ''}`}>
          <span>Nº</span>
          <strong>{ficha.numeroHermano ?? '—'}</strong>
        </div>
        <div className="titulo-ficha">
          <h2>
            {nombreCompleto}{' '}
            <span className={`pastilla ${ficha.estado === 'ACTIVO' ? 'pastilla-activo' : 'pastilla-baja'}`}>
              {ficha.estado === 'ACTIVO' ? 'Activo' : 'Baja'}
            </span>
          </h2>
          <p>
            {ficha.estado === 'ACTIVO'
              ? `Hermano desde el ${formatoFecha(ficha.fechaAlta)} · ${ficha.aniosAntiguedad} años de antigüedad`
              : `Baja el ${formatoFecha(ficha.fechaBaja)}${ficha.motivoBaja ? ` · ${NOMBRE_MOTIVO[ficha.motivoBaja]}` : ''}`}
          </p>
        </div>
        {puedeGestionar && !mostrandoBaja && (
          <div className="botones-ficha">
            <button onClick={alEditar}>Editar datos</button>
            {ficha.estado === 'ACTIVO' && (
              <button className="peligro" onClick={() => setMostrandoBaja(true)}>
                Dar de baja
              </button>
            )}
          </div>
        )}
      </header>

      {mostrandoBaja && (
        <FormularioBaja
          slug={hermandad.slug}
          hermanoId={hermanoId}
          nombre={nombreCompleto}
          alCancelar={() => setMostrandoBaja(false)}
          alTerminar={async () => {
            setMostrandoBaja(false)
            setFicha(await api.ficha(hermandad.slug, hermanoId))
          }}
        />
      )}

      {error && <p className="aviso" role="alert">{error}</p>}

      <div className="rejilla-ficha">
        <section className="tarjeta-ficha">
          <h3>Datos personales</h3>
          <dl>
            <dt>Nombre</dt>
            <dd>{ficha.nombre}</dd>
            <dt>Apellidos</dt>
            <dd>{[ficha.apellido1, ficha.apellido2].filter(Boolean).join(' ')}</dd>
            <dt>Nacimiento</dt>
            <dd>{ficha.fechaNacimiento ? formatoFecha(ficha.fechaNacimiento) : 'No consta'}</dd>
            <dt>DNI</dt>
            <dd className="fila-dni">
              <span className="dni">{dniCompleto ?? ficha.dniEnmascarado ?? 'No consta'}</span>
              {puedeVerDni && ficha.dniEnmascarado && (
                <button className="pequeno" onClick={alternarDni}>
                  {dniCompleto ? 'Ocultar' : 'Mostrar'}
                </button>
              )}
            </dd>
          </dl>
          <p className="nota">Dato cifrado. Cada consulta del DNI queda registrada.</p>
        </section>

        <section className="tarjeta-ficha">
          <h3>Contacto</h3>
          <dl>
            <dt>Móvil</dt>
            <dd>{ficha.telefonoMovil ?? 'No consta'}</dd>
            <dt>Teléfono fijo</dt>
            <dd>{ficha.telefonoFijo ?? 'No consta'}</dd>
            <dt>Correo</dt>
            <dd className="cortar">{ficha.email ?? 'No consta'}</dd>
            <dt>Dirección</dt>
            <dd>{direccion ?? 'No consta'}</dd>
          </dl>
        </section>

        {puedeVerCuotas(hermandad.rol) && <TarjetaCuotas hermandad={hermandad} hermanoId={hermanoId} />}

        <section className="tarjeta-ficha">
          <h3>Historial</h3>
          <ol className="historial">
            {ficha.historial.length === 0 && (
              <li>
                <span>{formatoFecha(ficha.fechaAlta)}</span>
                <strong>Alta en la hermandad</strong>
              </li>
            )}
            {ficha.historial.map((m, i) => (
              <li key={i}>
                <span>{formatoFecha(m.fecha)}</span>
                <strong>
                  {m.tipo === 'ALTA' ? 'Alta en la hermandad' : m.tipo === 'BAJA' ? 'Baja' : 'Readmisión'}
                  {m.motivo ? ` · ${NOMBRE_MOTIVO[m.motivo]}` : ''}
                </strong>
              </li>
            ))}
          </ol>
        </section>
      </div>
    </section>
  )
}

interface PropsBaja {
  slug: string
  hermanoId: string
  nombre: string
  alCancelar: () => void
  alTerminar: () => void
}

function FormularioBaja({ slug, hermanoId, nombre, alCancelar, alTerminar }: PropsBaja) {
  const [motivo, setMotivo] = useState<MotivoBaja | ''>('')
  const [fecha, setFecha] = useState(hoy())
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  async function confirmar(evento: FormEvent) {
    evento.preventDefault()
    if (!motivo) return
    setEnviando(true)
    setError(null)
    try {
      await api.baja(slug, hermanoId, { motivo, fecha })
      alTerminar()
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido registrar la baja.'))
      setEnviando(false)
    }
  }

  return (
    <form className="tarjeta-ficha panel-baja" onSubmit={confirmar}>
      <h3>Dar de baja a {nombre}</h3>
      <p>Los hermanos con número posterior subirán un puesto automáticamente.</p>

      <label htmlFor="motivo">Motivo de la baja</label>
      <select id="motivo" value={motivo} onChange={(e) => setMotivo(e.target.value as MotivoBaja)} required>
        <option value="">Elija un motivo…</option>
        {(Object.keys(NOMBRE_MOTIVO) as MotivoBaja[]).map((m) => (
          <option key={m} value={m}>{NOMBRE_MOTIVO[m]}</option>
        ))}
      </select>

      <label htmlFor="fecha-baja">Fecha de la baja</label>
      <input id="fecha-baja" type="date" value={fecha} max={hoy()} onChange={(e) => setFecha(e.target.value)} required />

      {error && <p className="error" role="alert">{error}</p>}

      <div className="acciones">
        <button type="button" className="secundario" onClick={alCancelar}>Cancelar</button>
        <button type="submit" className="peligro-relleno" disabled={!motivo || enviando}>
          {enviando ? 'Registrando…' : 'Confirmar la baja'}
        </button>
      </div>
    </form>
  )
}
