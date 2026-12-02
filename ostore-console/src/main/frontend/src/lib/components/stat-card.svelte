<script lang="ts">
  import type { Component } from 'svelte';
  import * as Card from '$lib/components/ui/card/index.js';

  /** Indicateur : libellé, valeur mise en avant et icône teintée. */
  let { icon: Icon, label, value }: { icon: Component; label: string; value: string | number } = $props();
</script>

<Card.Root class="shadow-sm">
  <Card.Header class="flex flex-row items-center gap-3">
    <div class="bg-primary/10 text-primary flex size-9 shrink-0 items-center justify-center rounded-lg">
      <Icon class="size-4" />
    </div>
    <div class="min-w-0">
      <Card.Description>{label}</Card.Description>
      <Card.Title class="truncate text-xl tabular-nums">{value}</Card.Title>
    </div>
  </Card.Header>
</Card.Root>
