/// <reference types="vitest/config" />
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'

// Vite's HTML pipeline can drop comments; make sure the backend's
// replacement markers survive in the built index.html.
function keepMarkers(): Plugin {
  return {
    name: 'keep-app-markers',
    enforce: 'post',
    transformIndexHtml(html) {
      let out = html
      if (!out.includes('<!--app-head-->')) {
        out = out.replace('</head>', '    <!--app-head-->\n  </head>')
      }
      if (!out.includes('<!--app-body-->')) {
        out = out.replace('<div id="root"></div>', '<div id="root"><!--app-body--></div>')
      }
      return out
    },
  }
}

export default defineConfig({
  plugins: [react(), keepMarkers()],
  build: {
    // Never inline fonts as data: URIs; the backend CSP would block them.
    assetsInlineLimit: 0,
  },
  server: {
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    environment: 'jsdom',
    css: { include: [/(tokens|print)\.css/] },
    globals: true,
    setupFiles: ['./src/test-setup.ts'],
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
    exclude: ['e2e/**', 'node_modules/**'],
  },
})
