import { useEffect, useState, type FormEvent } from 'react'
import { api, mensajeError, type Membresia } from '../../api/cliente'

interface Props {
  hermandad: Membresia
  hermanoId: string
  alTerminar: () => void
}

interface Formulario {
  nombre: string
  apellido1: string
  apellido2: string
  fechaNacimiento: string
  dni: string
  telefonoMovil: string
  telefonoFijo: string
  email: string
  calle: string
  codigoPostal: string
  localidad: string
  provincia: string
}

type Campo = keyof Formulario

const LETRAS_DNI = 'TRWAGMYFPDXBNJZSQVHLCKE'

/** Misma validación que el backend, para avisar antes de enviar. El backend sigue siendo quien decide. */
function dniValido(valor: string): boolean {
  const limpio = valor.replace(/[\s.-]/g, '').toUpperCase()
  if (!/^[XYZ]?\d{7,8}[A-Z]$/.test(limpio)) return false
  const numero = limpio.slice(0, -1).replace('X', '0').replace('Y', '1').replace('Z', '2')
  return LETRAS_DNI[Number(numero) % 23] === limpio.slice(-1)
}

const telefonoValido = (valor: string) => /^[+0-9 ]{9,20}$/.test(valor)
const vacio = (valor: string) => valor.trim() === ''
const nulo = (valor: string) => (vacio(valor) ? null : valor.trim())
const hoy = () => new Date().toLocaleDateString('sv-SE')

export function PantallaEditar({ hermandad, hermanoId, alTerminar }: Props) {
  const [datos, setDatos] = useState<Formulario | null>(null)
  const [version, setVersion] = useState(0)
  const [errores, setErrores] = useState<Partial<Record<Campo, string>>>({})
  const [errorGeneral, setErrorGeneral] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  // Carga la ficha y, si tiene DNI, el DNI completo (esa consulta queda auditada).
  useEffect(() => {
    let vigente = true
    ;(async () => {
      try {
        const ficha = await api.ficha(hermandad.slug, hermanoId)
        const dni = ficha.dniEnmascarado ? (await api.verDni(hermandad.slug, hermanoId)).dni : ''
        if (!vigente) return
        setVersion(ficha.version)
        setDatos({
          nombre: ficha.nombre,
          apellido1: ficha.apellido1,
          apellido2: ficha.apellido2 ?? '',
          fechaNacimiento: ficha.fechaNacimiento ?? '',
          dni,
          telefonoMovil: ficha.telefonoMovil ?? '',
          telefonoFijo: ficha.telefonoFijo ?? '',
          email: ficha.email ?? '',
          calle: ficha.direccion?.calle ?? '',
          codigoPostal: ficha.direccion?.codigoPostal ?? '',
          localidad: ficha.direccion?.localidad ?? '',
          provincia: ficha.direccion?.provincia ?? '',
        })
      } catch (e) {
        if (vigente) setErrorGeneral(mensajeError(e, 'No se ha podido cargar la ficha.'))
      }
    })()
    return () => {
      vigente = false
    }
  }, [hermandad.slug, hermanoId])

  function validar(d: Formulario): Partial<Record<Campo, string>> {
    const e: Partial<Record<Campo, string>> = {}
    if (vacio(d.nombre)) e.nombre = 'Escriba el nombre.'
    if (vacio(d.apellido1)) e.apellido1 = 'Escriba el primer apellido.'
    if (!vacio(d.dni) && !dniValido(d.dni)) e.dni = 'El DNI o NIE no es válido. Revise los números y la letra.'
    if (!vacio(d.telefonoMovil) && !telefonoValido(d.telefonoMovil)) e.telefonoMovil = 'Escriba solo números (mínimo 9).'
    if (!vacio(d.telefonoFijo) && !telefonoValido(d.telefonoFijo)) e.telefonoFijo = 'Escriba solo números (mínimo 9).'
    if (!vacio(d.email) && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(d.email)) e.email = 'El correo no parece correcto.'
    return e
  }

  async function guardar(evento: FormEvent) {
    evento.preventDefault()
    if (!datos) return
    const nuevosErrores = validar(datos)
    setErrores(nuevosErrores)
    setErrorGeneral(null)
    if (Object.keys(nuevosErrores).length > 0) {
      setErrorGeneral('Hay datos que revisar. Están marcados en rojo.')
      return
    }
    setEnviando(true)
    try {
      const hayDireccion = [datos.calle, datos.codigoPostal, datos.localidad, datos.provincia].some((v) => !vacio(v))
      await api.actualizar(hermandad.slug, hermanoId, {
        nombre: datos.nombre.trim(),
        apellido1: datos.apellido1.trim(),
        apellido2: nulo(datos.apellido2),
        fechaNacimiento: nulo(datos.fechaNacimiento),
        dni: nulo(datos.dni),
        telefonoMovil: nulo(datos.telefonoMovil),
        telefonoFijo: nulo(datos.telefonoFijo),
        email: nulo(datos.email),
        direccion: hayDireccion
          ? {
              calle: nulo(datos.calle),
              codigoPostal: nulo(datos.codigoPostal),
              localidad: nulo(datos.localidad),
              provincia: nulo(datos.provincia),
            }
          : null,
        version,
      })
      alTerminar()
    } catch (e) {
      setErrorGeneral(mensajeError(e, 'No se han podido guardar los cambios.'))
      setEnviando(false)
    }
  }

  if (!datos) {
    return (
      <section>
        <button className="enlace" onClick={alTerminar}>← Volver a la ficha</button>
        {errorGeneral ? <p className="aviso" role="alert">{errorGeneral}</p> : <p>Cargando…</p>}
      </section>
    )
  }

  // Campo de texto con su etiqueta y su mensaje de error asociado (accesible).
  function campo(id: Campo, etiqueta: string, opciones: { tipo?: string; opcional?: boolean; ayuda?: string; max?: string } = {}) {
    const error = errores[id]
    return (
      <div className="campo">
        <label htmlFor={id}>
          {etiqueta} {opciones.opcional && <span className="opcional">(opcional)</span>}
        </label>
        <input
          id={id}
          type={opciones.tipo ?? 'text'}
          max={opciones.max}
          value={datos![id]}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : opciones.ayuda ? `${id}-ayuda` : undefined}
          className={error ? 'campo-erroneo' : undefined}
          onChange={(e) => setDatos({ ...datos!, [id]: e.target.value })}
        />
        {opciones.ayuda && !error && <p id={`${id}-ayuda`} className="ayuda">{opciones.ayuda}</p>}
        {error && <p id={`${id}-error`} className="error-campo">{error}</p>}
      </div>
    )
  }

  return (
    <section>
      <button className="enlace" onClick={alTerminar}>← Volver a la ficha</button>
      <header className="cabecera-pagina">
        <div>
          <span className="antetitulo">Editar ficha</span>
          <h1>{[datos.nombre, datos.apellido1, datos.apellido2].filter(Boolean).join(' ')}</h1>
        </div>
      </header>

      <form className="formulario-edicion" onSubmit={guardar} noValidate>
        <fieldset className="tarjeta-ficha">
          <legend>Datos personales</legend>
          {campo('nombre', 'Nombre')}
          <div className="dos-columnas">
            {campo('apellido1', 'Primer apellido')}
            {campo('apellido2', 'Segundo apellido', { opcional: true })}
          </div>
          <div className="dos-columnas">
            {campo('fechaNacimiento', 'Fecha de nacimiento', { tipo: 'date', opcional: true, max: hoy() })}
            {campo('dni', 'DNI o NIE', { opcional: true, ayuda: 'Se guarda cifrado. Ejemplo: 12345678Z' })}
          </div>
        </fieldset>

        <fieldset className="tarjeta-ficha">
          <legend>Contacto</legend>
          <div className="dos-columnas">
            {campo('telefonoMovil', 'Móvil', { tipo: 'tel', opcional: true })}
            {campo('telefonoFijo', 'Teléfono fijo', { tipo: 'tel', opcional: true })}
          </div>
          {campo('email', 'Correo electrónico', { tipo: 'email', opcional: true })}
        </fieldset>

        <fieldset className="tarjeta-ficha">
          <legend>Dirección</legend>
          {campo('calle', 'Calle, número y piso', { opcional: true })}
          <div className="tres-columnas">
            {campo('codigoPostal', 'Código postal', { opcional: true })}
            {campo('localidad', 'Localidad', { opcional: true })}
            {campo('provincia', 'Provincia', { opcional: true })}
          </div>
        </fieldset>

        {errorGeneral && <p className="aviso" role="alert">{errorGeneral}</p>}

        <div className="acciones">
          <button type="button" className="secundario" onClick={alTerminar}>Cancelar</button>
          <button type="submit" disabled={enviando}>{enviando ? 'Guardando…' : 'Guardar cambios'}</button>
        </div>
      </form>
    </section>
  )
}
