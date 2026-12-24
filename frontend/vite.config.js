import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

const RENDER_API_URL = 'https://hrm-1e2n.onrender.com/api';

export default defineConfig(({ mode }) => ({
  plugins: [react()],
  // Android APK uses --mode android to target Render HTTPS API directly;
  // standard web builds (`npm run build` / Dockerfile) keep same-origin `/api`.
  define: mode === 'android'
    ? { 'import.meta.env.VITE_API_BASE_URL': JSON.stringify(RENDER_API_URL) }
    : {},
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
}));
