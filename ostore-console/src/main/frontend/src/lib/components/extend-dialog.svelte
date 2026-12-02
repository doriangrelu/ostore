<script lang="ts">
  import { untrack } from 'svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { EXTENSION_PRESETS, isIsoDuration } from '$lib/transactions';

  /**
   * Prolongation d'une transaction : une durée proposée ou saisie (ISO-8601), comptée à partir de maintenant.
   * onextend renvoie true quand la prolongation a réussi : la fenêtre se ferme alors.
   */
  let {
    open = $bindable(false),
    onextend,
  }: { open?: boolean; onextend: (ttl: string) => Promise<boolean> } = $props();

  let custom = $state('');
  let busy = $state(false);

  const customValid = $derived(isIsoDuration(custom.trim()));

  $effect(() => {
    if (open) {
      untrack(() => (custom = ''));
    }
  });

  async function extend(ttl: string): Promise<void> {
    busy = true;
    try {
      open = !(await onextend(ttl));
    } finally {
      busy = false;
    }
  }

  function submitCustom(event: SubmitEvent): void {
    event.preventDefault();
    if (customValid) {
      extend(custom.trim().toUpperCase());
    }
  }
</script>

<Dialog.Root bind:open>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{i18n.t.transactions.extendTitle}</Dialog.Title>
      <Dialog.Description>{i18n.t.transactions.extendText}</Dialog.Description>
    </Dialog.Header>
    <div class="flex flex-wrap gap-2">
      {#each EXTENSION_PRESETS as preset (preset)}
        <Button variant="outline" disabled={busy} onclick={() => extend(preset)}>
          {i18n.t.transactions.extendPreset(preset)}
        </Button>
      {/each}
    </div>
    <form class="grid gap-2" onsubmit={submitCustom}>
      <Label for="extend-custom">{i18n.t.transactions.customDuration}</Label>
      <div class="flex gap-2">
        <Input
          id="extend-custom"
          class="font-mono"
          placeholder="PT2H30M"
          aria-invalid={custom.trim() !== '' && !customValid}
          aria-describedby={custom.trim() !== '' && !customValid ? 'extend-custom-hint' : undefined}
          bind:value={custom}
        />
        <Button type="submit" disabled={busy || !customValid}>{i18n.t.transactions.extend}</Button>
      </div>
      {#if custom.trim() !== '' && !customValid}
        <p id="extend-custom-hint" class="text-destructive text-sm">{i18n.t.transactions.invalidDuration}</p>
      {/if}
    </form>
  </Dialog.Content>
</Dialog.Root>
