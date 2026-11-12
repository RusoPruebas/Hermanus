import { useState, type FormEvent } from 'react'
import { api, mensajeError, type Membresia } from '../../api/cliente'

interface Props {
  hermandad: Membresia
  alCancelar: () => void
  alCrear: (hermanoId: string) => void
}

const hoy = () => new Date().toLocaleDateString('sv-SE') // AAAA-MM-DD en hora local

export function PantallaAlta({ hermandad, alCancelar, alCrear }: Props) {
  const [nombre, setNombre] = useState('')
  const [apellido1, setApellido1] = useState('')
  const [apellido2, setApellido2] = useState('')
  const [fechaNacimiento, setFechaNacimiento] = useState('')
  const [fechaAlta, setFechaAlta] = useState(hoy())
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  async function guardar(evento: FormEvent) {
    evento.preventDefault()
    setEnviando(true)
    setError(null)
    try {
      const creado = await api.alta(hermandad.slug, {
        nombre,
        apellido1,
        apellido2: apellido2 || undefined,
        fechaNacimiento: fechaNacimiento || undefined,
        fechaAlta,
      })
      alCrear(creado.id)
    } catch (e) {
      setError(mensajeError(e, 'No se ha podido dar de alta al hermano.'))
      setEnviando(false)
    }
  }

  return (
    <section>
      <button className="enlace" onClick={alCancelar}>← Volver al censo</button>
      <form className="tarjeta-ficha formulario" onSubmit={guardar}>
        <h2>Nuevo hermano</h2>
        <p className="subtitulo">El número de registro y el número de hermano se asignan automáticamente.</p>

        <label htmlFor="nombre">Nombre</label>
        <input id="nombre" value={nombre} onChange={(e) => setNombre(e.target.value)} required autoFocus />

        <div className="dos-columnas">
          <div>
            <label htmlFor="apellido1">Primer apellido</label>
            <input id="apellido1" value={apellido1} onChange={(e) => setApellido1(e.target.value)} required />
          </div>
          <div>
            <label htmlFor="apellido2">Segundo apellido <span className="opcional">(opcional)</span></label>
            <input id="apellido2" value={apellido2} onChange={(e) => setApellido2(e.target.value)} />
          </div>
        </div>

        <div className="dos-columnas">
          <div>
            <label htmlFor="fecha-alta">Fecha de alta</label>
            <input id="fecha-alta" type="date" value={fechaAlta} max={hoy()} onChange={(e) => setFechaAlta(e.target.value)} required />
          </div>
          <div>
            <label htmlFor="nacimiento">Fecha de nacimiento <span className="opcional">(opcional)</span></label>
            <input id="nacimiento" type="date" value={fechaNacimiento} max={hoy()} onChange={(e) => setFechaNacimiento(e.target.value)} />
          </div>
        </div>

        {error && <p className="error" role="alert">{error}</p>}

        <div className="acciones">
          <button type="button" className="secundario" onClick={alCancelar}>Cancelar</button>
          <button type="submit" disabled={enviando || !nombre.trim() || !apellido1.trim()}>
            {enviando ? 'Guardando…' : 'Dar de alta'}
          </button>
        </div>
      </form>
    </section>
  )
}
