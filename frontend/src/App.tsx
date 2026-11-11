import { useEffect, useState } from 'react'
import { api, type Membresia, type Rol, type UsuarioActual } from './api/cliente'
import { PantallaLogin } from './funcionalidades/auth/PantallaLogin'
import { PantallaCenso } from './funcionalidades/censo/PantallaCenso'

const NOMBRE_ROL: Record<Rol, string> = {
  HERMANO_MAYOR: 'Hermano Mayor',
  SECRETARIO: 'Secretaría',
  TESORERO: 'Tesorería',
  JUNTA: 'Junta de Gobierno',
}

type Estado =
  | { tipo: 'comprobando' }
  | { tipo: 'sin-sesion' }
  | { tipo: 'con-sesion'; usuario: UsuarioActual }

export default function App() {
  const [estado, setEstado] = useState<Estado>({ tipo: 'comprobando' })
  const [hermandad, setHermandad] = useState<Membresia | null>(null)

  // Al abrir la app: preparar CSRF y comprobar si ya había una sesión abierta.
  useEffect(() => {
    api
      .prepararCsrf()
      .then(() => api.yo())
      .then((usuario) => entrar(usuario))
      .catch(() => setEstado({ tipo: 'sin-sesion' }))
  }, [])

  function entrar(usuario: UsuarioActual) {
    setEstado({ tipo: 'con-sesion', usuario })
    // Si solo pertenece a una hermandad, entramos directamente en ella.
    setHermandad(usuario.hermandades.length === 1 ? usuario.hermandades[0] : null)
  }

  async function salir() {
    await api.logout().catch(() => undefined)
    await api.prepararCsrf().catch(() => undefined)
    setHermandad(null)
    setEstado({ tipo: 'sin-sesion' })
  }

  if (estado.tipo === 'comprobando') {
    return <p className="centrado">Cargando…</p>
  }
  if (estado.tipo === 'sin-sesion') {
    return <PantallaLogin alEntrar={entrar} />
  }

  const { usuario } = estado

  return (
    <>
      <header className="cabecera">
        <div>
          <strong className="marca">Hermanus</strong>
          {hermandad && <span className="hermandad-actual">{hermandad.hermandad}</span>}
        </div>
        <div className="usuario">
          <span>
            {usuario.nombre}
            {hermandad && ` · ${hermandad.cargo ?? NOMBRE_ROL[hermandad.rol]}`}
          </span>
          {hermandad && usuario.hermandades.length > 1 && (
            <button className="secundario" onClick={() => setHermandad(null)}>
              Cambiar de hermandad
            </button>
          )}
          <button className="secundario" onClick={salir}>
            Cerrar sesión
          </button>
        </div>
      </header>

      <main className="contenido">
        {hermandad ? (
          <PantallaCenso hermandad={hermandad} />
        ) : (
          <section>
            <h2>¿Con qué hermandad quiere trabajar?</h2>
            {usuario.hermandades.length === 0 && (
              <p className="aviso">Su usuario todavía no pertenece a ninguna hermandad.</p>
            )}
            <ul className="lista-hermandades">
              {usuario.hermandades.map((m) => (
                <li key={m.slug}>
                  <button onClick={() => setHermandad(m)}>
                    <span className="nombre">{m.hermandad}</span>
                    <span className="cargo">{m.cargo ?? NOMBRE_ROL[m.rol]}</span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        )}
      </main>
    </>
  )
}
