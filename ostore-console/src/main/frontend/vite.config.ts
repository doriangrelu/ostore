import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

// Développement : l'API est relayée vers l'application OStore locale.
export default defineConfig({
  plugins: [sveltekit()],
  server: {
    proxy: {
      '/api': 'http://127.0.0.1:8080',
    },
  },
});
