import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vitejs.dev/config/
export default defineConfig({
  plugins: [react()],
  build: {
    // The landing page's 3D scene (three.js + react-three-fiber) is one ~940 kB chunk.
    // It is loaded lazily, only on the landing page and after the text has rendered,
    // so it never blocks the dashboards; raise the warning limit to match it.
    chunkSizeWarningLimit: 1000,
  },
})
