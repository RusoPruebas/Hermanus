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
    <main className="centrado">
      <form className="tarjeta" onSubmit={entrar} noValidate>
        <h1>Hermanus</h1>
        <p className="subtitulo">Gestión de la hermandad</p>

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
    </main>
  )
}
