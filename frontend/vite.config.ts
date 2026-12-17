import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    // Polling also catches edits when native filesystem events are missed.
    watch: { usePolling: true, interval: 300 },
    proxy: {
      '/api': {
        target: process.env.CAPSTONE_API_PROXY_TARGET ?? 'http://localhost:8080',
        changeOrigin: true,
        configure(proxy) {
          proxy.on('proxyReq', (proxyRequest, request) => {
            // Same-origin browser requests are internal after the dev proxy hop.
            // Keep foreign origins intact so the backend still checks them.
            const localPort = request.socket.localPort
            const localOrigins = [`http://localhost:${localPort}`, `http://127.0.0.1:${localPort}`]
            if (localOrigins.includes(request.headers.origin ?? '')) {
              proxyRequest.removeHeader('origin')
            }
          })
        },
      },
    },
  },
})
