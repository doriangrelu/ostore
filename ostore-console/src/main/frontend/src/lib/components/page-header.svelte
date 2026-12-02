<script lang="ts">
  import type { Component, Snippet } from 'svelte';

  /** En-tête de page : icône teintée, titre, sous-titre et actions à droite. */
  let {
    icon: Icon,
    title,
    description,
    back,
    badge,
    actions,
  }: {
    icon: Component;
    title: string;
    description?: string;
    back?: Snippet;
    badge?: Snippet;
    actions?: Snippet;
  } = $props();
</script>

<div class="flex flex-wrap items-center gap-3">
  {@render back?.()}
  <div class="bg-primary/10 text-primary ring-primary/20 flex size-10 shrink-0 items-center justify-center rounded-xl ring-1">
    <Icon class="size-5" />
  </div>
  <div class="min-w-0">
    <div class="flex flex-wrap items-center gap-2">
      <h1 class="text-xl font-semibold tracking-tight break-all md:text-2xl">{title}</h1>
      {@render badge?.()}
    </div>
    {#if description}
      <p class="text-muted-foreground text-sm">{description}</p>
    {/if}
  </div>
  {#if actions}
    <div class="ml-auto flex flex-wrap gap-2">{@render actions()}</div>
  {/if}
</div>
