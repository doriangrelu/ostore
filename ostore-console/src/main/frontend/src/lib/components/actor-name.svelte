<script lang="ts">
  import type { Actor } from '$lib/api/client';

  /** Qui a agi sur une transaction : nom lisible, sujet du jeton au survol ; un tiret s'il n'y en a pas. */
  let { actor }: { actor: Actor | null | undefined } = $props();
</script>

{#if actor}
  <span title={actor.sub}>{actor.name}</span>
{:else}
  <span class="text-muted-foreground">—</span>
{/if}
