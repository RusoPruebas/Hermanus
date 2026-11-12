import { useState, type FormEvent } from 'react'
import { api, ErrorApi, type UsuarioActual } from '../../api/cliente'

interface Props {
  alEntrar: (usuario: UsuarioActual) => void
}

export function PantallaLogin({ alEntrar }: Props) {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  async function entrar(evento: FormEvent) {
    evento.preventDefault()
    setError(null)
    setEnviando(true)
    try {
      const usuario = await api.login(email, password)
      await api.prepararCsrf() // nuevo token para la sesión recién creada
      alEntrar(usuario)
    } catch (e) {
      setError(
        e instanceof ErrorApi && e.estado === 401
          ? 'El correo o la contraseña no son correctos.'
          : 'No se ha podido conectar. Inténtelo de nuevo en unos minutos.',
      )
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="login">
      <section className="login-marca">
        <div className="login-logo">
          <span className="login-sello" aria-hidden="true">H</span>
          <span className="marca">Hermanus</span>
        </div>
        <div className="login-mensaje">
          <div className="filete" />
          <h1>La secretaría y la tesorería de tu hermandad, en un solo lugar.</h1>
          <p>Censo de hermanos, cuotas y recibos, actas de cabildo. Ordenado, seguro y fácil de usar.</p>
        </div>
        <p className="login-pie">Datos protegidos y alojados en la Unión Europea</p>
      </section>

      <section className="login-formulario">
        <form onSubmit={entrar} noValidate>
          <h2>Bienvenido</h2>
          <p className="subtitulo">Entra con tu correo electrónico y tu contraseña.</p>

          <label htmlFor="email">Correo electrónico</label>
          <input
            id="email"
            type="email"
            autoComplete="username"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
          />

          <label htmlFor="password">Contraseña</label>
          <input
            id="password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />

          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}

          <button type="submit" disabled={enviando || !email || !password}>
            {enviando ? 'Entrando…' : 'Entrar'}
          </button>
        </form>
      </section>
    </div>
  )
}
