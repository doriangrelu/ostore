<script lang="ts">
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Driver, type Layout, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import StorageFields from '$lib/components/storage-fields.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Création d'un bucket : son nom et son driver (celui par défaut présélectionné). oncreated suit une création. */
  let { open = $bindable(false), oncreated }: { open?: boolean; oncreated: () => unknown } = $props();

  let name = $state('');
  let driver = $state('');
  let drivers = $state<Driver[]>([]);
  let layouts = $state<Layout[]>([]);
  let layout = $state('');
  let location = $state('');
  let locationValid = $state(true);
  let busy = $state(false);

  function label(candidate: Driver): string {
    const id = candidate.id ?? '';
    return `${candidate.isDefault ? i18n.t.buckets.driverDefault(id) : id} · ${candidate.type ?? ''}`;
  }

  const selected = $derived(drivers.find((candidate) => candidate.id === driver));

  /** Drivers configurés et stratégies de chemins disponibles. */
  async function loadChoices(): Promise<void> {
    const [result, available] = await Promise.all([
      attempt(() => api.GET('/api/v1/drivers')),
      attempt(() => api.GET('/api/v1/layouts')),
    ]);
    if (available?.data) {
      layouts = available.data.layouts ?? [];
    } else if (available) {
      notifyProblem(available.error, available.response);
    }
    if (result?.data) {
      drivers = result.data.drivers ?? [];
      // Le driver par défaut n'est présélectionné que si aucun n'a été choisi pendant le chargement.
      if (driver === '') {
        driver = drivers.find((candidate) => candidate.isDefault)?.id ?? '';
      }
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  async function create(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const bucket = name.trim();

    busy = true;
    try {
      const storage = { layout: layout || undefined, location: location.trim() || undefined };
      const body = { name: bucket, driver: driver || undefined, storage };
      const result = await attempt(() => api.POST('/api/v1/buckets', { body }));
      if (!result) {
        return;
      }
      if (result.error) {
        notifyProblem(result.error, result.response);
        return;
      }

      toast.success(i18n.t.buckets.created(bucket));
      open = false;
      await oncreated();
    } finally {
      busy = false;
    }
  }

  // Champs remis à zéro et drivers relus à chaque ouverture.
  $effect(() => {
    if (open) {
      untrack(() => {
        name = '';
        driver = '';
        layout = '';
        location = '';
        loadChoices();
      });
    }
  });
</script>

<Dialog.Root bind:open>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{i18n.t.buckets.createTitle}</Dialog.Title>
    </Dialog.Header>
    <form class="grid gap-4" onsubmit={create}>
      <div class="grid gap-2">
        <Label for="bucket-name">{i18n.t.common.name}</Label>
        <Input id="bucket-name" required minlength={3} maxlength={63} bind:value={name} />
        <p class="text-muted-foreground text-sm">{i18n.t.buckets.nameHint}</p>
      </div>
      <div class="grid gap-2">
        <Label for="bucket-driver">{i18n.t.buckets.driver}</Label>
        <Select.Root type="single" bind:value={driver}>
          <Select.Trigger id="bucket-driver" class="w-full">{selected ? label(selected) : '—'}</Select.Trigger>
          <Select.Content>
            {#each drivers as candidate (candidate.id)}
              <Select.Item value={candidate.id ?? ''} label={label(candidate)} />
            {/each}
          </Select.Content>
        </Select.Root>
        <p class="text-muted-foreground text-sm">{i18n.t.buckets.driverHint}</p>
      </div>
      <StorageFields bind:layout bind:location bind:valid={locationValid} {layouts} driverLayout={selected?.defaultLayout} />
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (open = false)} disabled={busy}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy || !locationValid}>{i18n.t.common.create}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
