<script lang="ts">
  import type { Component } from 'svelte';

  /** Liste vide : icône discrète et message. */
  let { icon: Icon, text }: { icon: Component; text: string } = $props();
</script>

<div class="text-muted-foreground flex flex-col items-center gap-2 rounded-xl border border-dashed py-10 text-sm">
  <Icon class="size-6 opacity-60" />
  <p>{text}</p>
</div>
