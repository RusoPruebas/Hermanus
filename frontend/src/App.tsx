import { useEffect, useState, type ReactNode } from 'react'
import { api, puedeVerCenso, puedeVerCuotas, type Membresia, type ResumenEmision, type Rol, type UsuarioActual } from './api/cliente'
import { PantallaLogin } from './funcionalidades/auth/PantallaLogin'
import { PantallaCenso } from './funcionalidades/censo/PantallaCenso'
import { PantallaFicha } from './funcionalidades/censo/PantallaFicha'
import { PantallaAlta } from './funcionalidades/censo/PantallaAlta'
import { PantallaEditar } from './funcionalidades/censo/PantallaEditar'
import { PantallaImportarCenso } from './funcionalidades/censo/PantallaImportarCenso'
import { PantallaCuotas } from './funcionalidades/cuotas/PantallaCuotas'
import { PantallaRecibos } from './funcionalidades/cuotas/PantallaRecibos'
import { PantallaActas } from './funcionalidades/actas/PantallaActas'
import { PantallaActa } from './funcionalidades/actas/PantallaActa'
import { PantallaRedactarActa } from './funcionalidades/actas/PantallaRedactarActa'
import { PantallaImportarActas } from './funcionalidades/actas/PantallaImportarActas'

export const NOMBRE_ROL: Record<Rol, string> = {
  HERMANO_MAYOR: 'Hermano Mayor',
  SECRETARIO: 'Secretaría',
  TESORERO: 'Tesorería',
  JUNTA: 'Junta de Gobierno',
}

// Pantalla dentro de la hermandad. (Con React Router cada una tendrá su URL; llegará en la Fase 3.)
type Vista =
  | { tipo: 'censo' }
  | { tipo: 'ficha'; id: string }
  | { tipo: 'editar'; id: string }
  | { tipo: 'alta' }
  | { tipo: 'importar-censo' }
  | { tipo: 'cuotas' }
  | { tipo: 'recibos'; emision: ResumenEmision }
  | { tipo: 'actas' }
  | { tipo: 'acta'; id: string }
  | { tipo: 'redactar-acta'; id?: string }
  | { tipo: 'importar-actas' }

type Estado =
  | { tipo: 'comprobando' }
  | { tipo: 'sin-sesion' }
  | { tipo: 'con-sesion'; usuario: UsuarioActual }

export default function App() {
  const [estado, setEstado] = useState<Estado>({ tipo: 'comprobando' })
  const [hermandad, setHermandad] = useState<Membresia | null>(null)
  const [vista, setVista] = useState<Vista>({ tipo: 'censo' })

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
    elegirHermandad(usuario.hermandades.length === 1 ? usuario.hermandades[0] : null)
  }

  function elegirHermandad(m: Membresia | null) {
    setHermandad(m)
    // La Junta no tiene acceso al censo: entra directamente en Actas.
    setVista(m && !puedeVerCenso(m.rol) ? { tipo: 'actas' } : { tipo: 'censo' })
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

  if (!hermandad) {
    return (
      <main className="selector">
        <div className="selector-caja">
          <span className="marca-grande">Hermanus</span>
          <h1>¿Con qué hermandad quiere trabajar?</h1>
          {usuario.hermandades.length === 0 && (
            <p className="aviso">Su usuario todavía no pertenece a ninguna hermandad.</p>
          )}
          <ul className="lista-hermandades">
            {usuario.hermandades.map((m) => (
              <li key={m.slug}>
                <button onClick={() => elegirHermandad(m)}>
                  <span className="nombre">{m.hermandad}</span>
                  <span className="cargo">{m.cargo ?? NOMBRE_ROL[m.rol]}</span>
                </button>
              </li>
            ))}
          </ul>
          <button className="enlace" onClick={salir}>Cerrar sesión</button>
        </div>
      </main>
    )
  }

  const enCuotas = vista.tipo === 'cuotas' || vista.tipo === 'recibos'
  const enActas = ['actas', 'acta', 'redactar-acta', 'importar-actas'].includes(vista.tipo)
  const enCenso = !enCuotas && !enActas

  return (
    <div className="aplicacion">
      <nav className="lateral" aria-label="Menú principal">
        <div className="lateral-marca">
          <span className="marca">Hermanus</span>
          <span className="lateral-hermandad">{hermandad.hermandad}</span>
        </div>

        <div className="lateral-menu">
          {puedeVerCenso(hermandad.rol) && (
            <ElementoMenu activo={enCenso} icono={<IconoCenso />} alPulsar={() => setVista({ tipo: 'censo' })}>
              Censo
            </ElementoMenu>
          )}
          {puedeVerCuotas(hermandad.rol) && (
            <ElementoMenu activo={enCuotas} icono={<IconoRecibo />} alPulsar={() => setVista({ tipo: 'cuotas' })}>
              Cuotas y recibos
            </ElementoMenu>
          )}
          <ElementoMenu activo={enActas} icono={<IconoActa />} alPulsar={() => setVista({ tipo: 'actas' })}>
            Actas
          </ElementoMenu>
        </div>

        <div className="lateral-usuario">
          <strong>{usuario.nombre}</strong>
          <span>{hermandad.cargo ?? NOMBRE_ROL[hermandad.rol]}</span>
          {usuario.hermandades.length > 1 && (
            <button className="enlace-claro" onClick={() => elegirHermandad(null)}>
              Cambiar de hermandad
            </button>
          )}
          <button className="enlace-claro" onClick={salir}>Cerrar sesión</button>
        </div>
      </nav>

      <main className="contenido">
        {vista.tipo === 'censo' && (
          <PantallaCenso
            hermandad={hermandad}
            alVerFicha={(id) => setVista({ tipo: 'ficha', id })}
            alNuevo={() => setVista({ tipo: 'alta' })}
            alImportar={() => setVista({ tipo: 'importar-censo' })}
          />
        )}
        {vista.tipo === 'ficha' && (
          <PantallaFicha
            hermandad={hermandad}
            hermanoId={vista.id}
            alVolver={() => setVista({ tipo: 'censo' })}
            alEditar={() => setVista({ tipo: 'editar', id: vista.id })}
          />
        )}
        {vista.tipo === 'editar' && (
          <PantallaEditar
            hermandad={hermandad}
            hermanoId={vista.id}
            alTerminar={() => setVista({ tipo: 'ficha', id: vista.id })}
          />
        )}
        {vista.tipo === 'cuotas' && (
          <PantallaCuotas
            hermandad={hermandad}
            alVerRecibos={(emision) => setVista({ tipo: 'recibos', emision })}
            alVerHermano={(id) => setVista({ tipo: 'ficha', id })}
          />
        )}
        {vista.tipo === 'recibos' && (
          <PantallaRecibos hermandad={hermandad} emision={vista.emision} alVolver={() => setVista({ tipo: 'cuotas' })} />
        )}
        {vista.tipo === 'actas' && (
          <PantallaActas
            hermandad={hermandad}
            alVerActa={(id) => setVista({ tipo: 'acta', id })}
            alRedactar={() => setVista({ tipo: 'redactar-acta' })}
            alImportar={() => setVista({ tipo: 'importar-actas' })}
          />
        )}
        {vista.tipo === 'acta' && (
          <PantallaActa
            hermandad={hermandad}
            actaId={vista.id}
            alVolver={() => setVista({ tipo: 'actas' })}
            alEditar={() => setVista({ tipo: 'redactar-acta', id: vista.id })}
          />
        )}
        {vista.tipo === 'redactar-acta' && (
          <PantallaRedactarActa
            hermandad={hermandad}
            actaId={vista.id}
            alGuardar={(id) => setVista({ tipo: 'acta', id })}
            alCancelar={() => setVista(vista.id ? { tipo: 'acta', id: vista.id } : { tipo: 'actas' })}
          />
        )}
        {vista.tipo === 'importar-actas' && (
          <PantallaImportarActas hermandad={hermandad} alTerminar={() => setVista({ tipo: 'actas' })} />
        )}
        {vista.tipo === 'importar-censo' && (
          <PantallaImportarCenso hermandad={hermandad} alTerminar={() => setVista({ tipo: 'censo' })} />
        )}
        {vista.tipo === 'alta' && (
          <PantallaAlta
            hermandad={hermandad}
            alCancelar={() => setVista({ tipo: 'censo' })}
            alCrear={(id) => setVista({ tipo: 'ficha', id })}
          />
        )}
      </main>
    </div>
  )
}

interface PropsMenu {
  children: ReactNode
  icono: ReactNode
  activo?: boolean
  proximamente?: boolean
  alPulsar?: () => void
}

function ElementoMenu({ children, icono, activo, proximamente, alPulsar }: PropsMenu) {
  return (
    <button
      className={`menu-elemento ${activo ? 'menu-activo' : ''}`}
      aria-current={activo ? 'page' : undefined}
      disabled={proximamente}
      onClick={alPulsar}
    >
      {icono}
      <span>{children}</span>
      {proximamente && <span className="menu-proximamente">Próximamente</span>}
    </button>
  )
}

const propsIcono = {
  width: 22,
  height: 22,
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
  'aria-hidden': true,
}

function IconoCenso() {
  return (
    <svg {...propsIcono}>
      <circle cx="9" cy="8" r="3.5" />
      <path d="M2.5 20c.8-3.6 3.4-5.5 6.5-5.5s5.7 1.9 6.5 5.5" />
      <circle cx="17" cy="9" r="2.6" />
      <path d="M16 14.6c2.6.2 4.6 1.9 5.4 5.4" />
    </svg>
  )
}

function IconoRecibo() {
  return (
    <svg {...propsIcono}>
      <path d="M6 3h12v18l-3-2-3 2-3-2-3 2z" />
      <path d="M9 8h6M9 12h6" />
    </svg>
  )
}

function IconoActa() {
  return (
    <svg {...propsIcono}>
      <path d="M7 3h7l5 5v13H7z" />
      <path d="M14 3v5h5" />
      <path d="M10 13h6M10 17h6" />
    </svg>
  )
}
