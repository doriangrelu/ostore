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
    // Politique de contenu en balise <meta>, avec l'empreinte du script de démarrage que SvelteKit écrit dans la page.
    // frame-ancestors, qu'une balise <meta> ne peut pas porter, reste dans l'en-tête servi par OStore.
    csp: {
      mode: 'hash',
      directives: {
        'default-src': ['self'],
        'script-src': ['self'],
        // Styles en ligne : attributs style posés par Svelte et les composants (positions, largeurs). Les scripts, eux,
        // restent limités au domaine et à l'empreinte du script de démarrage.
        'style-src': ['self', 'unsafe-inline'],
        'img-src': ['self', 'data:'],
        'font-src': ['self'],
        'connect-src': ['self'],
        'object-src': ['none'],
        'base-uri': ['self'],
        'form-action': ['self'],
      },
    },
  },
};

export default config;
