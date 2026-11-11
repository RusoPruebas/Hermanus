import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// En desarrollo, Vite reenvía /api al backend (puerto 8080). Así el navegador
// ve un único origen (localhost:5173): las cookies de sesión y CSRF funcionan
// sin configurar CORS. En producción, backend y frontend irán en el mismo dominio.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
