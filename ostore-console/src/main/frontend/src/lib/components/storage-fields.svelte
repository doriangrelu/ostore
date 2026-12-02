<script lang="ts">
  import type { Layout } from '$lib/api/client';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { isValidLocation } from '$lib/storage';

  /**
   * Réglages de stockage d'un bucket (ADR-0019 §2) : stratégie de chemins (vide = celle du driver) et emplacement
   * relatif. valid indique au formulaire si l'emplacement saisi est acceptable.
   */
  let {
    layout = $bindable(''),
    location = $bindable(''),
    valid = $bindable(true),
    layouts,
    driverLayout,
  }: {
    layout?: string;
    location?: string;
    valid?: boolean;
    layouts: Layout[];
    driverLayout: string | undefined;
  } = $props();

  const fromDriver = $derived(i18n.t.storage.layoutFromDriver(driverLayout ?? '—'));
  const description = $derived(layouts.find((candidate) => candidate.name === (layout || driverLayout))?.description);
  const locationValid = $derived(isValidLocation(location.trim()));

  $effect(() => {
    valid = locationValid;
  });
</script>

<div class="grid gap-2">
  <Label for="storage-layout">{i18n.t.storage.layout}</Label>
  <Select.Root type="single" bind:value={layout}>
    <Select.Trigger id="storage-layout" class="w-full">{layout || fromDriver}</Select.Trigger>
    <Select.Content>
      <Select.Item value="" label={fromDriver} />
      {#each layouts as candidate (candidate.name)}
        <Select.Item value={candidate.name ?? ''} label={candidate.name} />
      {/each}
    </Select.Content>
  </Select.Root>
  {#if description}
    <p class="text-muted-foreground text-sm">{description}</p>
  {/if}
</div>
<div class="grid gap-2">
  <Label for="storage-location">{i18n.t.storage.location}</Label>
  <Input
    id="storage-location"
    class="font-mono"
    placeholder={i18n.t.storage.locationPlaceholder}
    aria-invalid={!locationValid}
    aria-describedby="storage-location-hint"
    bind:value={location}
  />
  <p id="storage-location-hint" class={locationValid ? 'text-muted-foreground text-sm' : 'text-destructive text-sm'}>
    {locationValid ? i18n.t.storage.locationHint : i18n.t.storage.locationInvalid}
  </p>
</div>
