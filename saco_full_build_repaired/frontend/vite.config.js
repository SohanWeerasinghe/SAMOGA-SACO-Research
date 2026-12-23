import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Backend address. Override with SACO_API_URL (docker-compose does).
const api = process.env.SACO_API_URL || 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: {
      // Proxy all /api/* calls to Spring Boot so no CORS issues in dev
      '/api': {
        target: api,
        changeOrigin: false,
      },
      // WebSocket proxy
      '/ws': {
        target: api,
        changeOrigin: false,
        ws: true,
      },
    },
  },
})
