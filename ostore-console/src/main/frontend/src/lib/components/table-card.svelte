<script lang="ts">
  import type { Snippet } from 'svelte';

  /** Cadre d'un tableau : bord arrondi, fond de carte et ombre douce, défilement horizontal sur petit écran. */
  let { children }: { children: Snippet } = $props();
</script>

<div class="bg-card overflow-x-auto rounded-xl border shadow-sm [&_th]:first:pl-4 [&_td]:first:pl-4">
  {@render children()}
</div>
