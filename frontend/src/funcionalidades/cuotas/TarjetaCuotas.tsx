import { useEffect, useState } from 'react'
import { api, euros, pdf, type Membresia, type ReciboVista } from '../../api/cliente'
import { EstadoPastilla } from './PantallaRecibos'

interface Props {
  hermandad: Membresia
  hermanoId: string
}

/** Tarjeta "Cuotas" de la ficha del hermano: sus recibos más recientes. */
export function TarjetaCuotas({ hermandad, hermanoId }: Props) {
  const [recibos, setRecibos] = useState<ReciboVista[] | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    api.recibosDeHermano(hermandad.slug, hermanoId).then(setRecibos).catch(() => setError(true))
  }, [hermandad.slug, hermanoId])

  const deuda = (recibos ?? []).filter((r) => r.vencido).reduce((s, r) => s + r.importe, 0)

  return (
    <section className="tarjeta-ficha">
      <h3>Cuotas</h3>
      {error && <p>No se han podido cargar los recibos.</p>}
      {!error && !recibos && <p>Cargando…</p>}
      {recibos && recibos.length === 0 && <p>Todavía no tiene recibos emitidos.</p>}
      {recibos && recibos.length > 0 && (
        <>
          {deuda > 0 && <p className="aviso aviso-compacto">Tiene recibos vencidos por {euros(deuda)}.</p>}
          <ul className="recibos-ficha">
            {recibos.slice(0, 5).map((r) => (
              <li key={r.id}>
                <div>
                  <strong>{r.cuota} {r.periodo}</strong>
                  <span>Recibo {r.numero} · {euros(r.importe)}</span>
                </div>
                <div className="recibo-ficha-derecha">
                  <EstadoPastilla recibo={r} />
                  <a className="enlace-boton" href={pdf.recibo(hermandad.slug, r.id)} target="_blank" rel="noopener">PDF</a>
                </div>
              </li>
            ))}
          </ul>
          {recibos.length > 5 && <p className="nota">Se muestran los 5 más recientes de {recibos.length}.</p>}
        </>
      )}
    </section>
  )
}
