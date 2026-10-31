import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: {
      // Proxy all /api/* calls to Spring Boot so no CORS issues in dev
      '/api': {
        target: 'http://localhost:8081',
        changeOrigin: false,
      },
      // WebSocket proxy
      '/ws': {
        target: 'http://localhost:8081',
        changeOrigin: false,
        ws: true,
      },
    },
  },
})
