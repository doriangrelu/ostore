import adapter from '@sveltejs/adapter-static';
import { vitePreprocess } from '@sveltejs/vite-plugin-svelte';

/**
 * SPA statique (ADR-0017) : aucun rendu serveur, fichiers produits dans les ressources du jar et servis par OStore
 * sous /console ; toute route inconnue reçoit index.html.
 *
 * @type {import('@sveltejs/kit').Config}
 */
const config = {
  preprocess: vitePreprocess(),
  kit: {
    adapter: adapter({
      pages: '../../../target/classes/ostore-console',
      assets: '../../../target/classes/ostore-console',
      fallback: 'index.html',
    }),
    paths: {
      base: '/console',
    },
  },
};

export default config;
