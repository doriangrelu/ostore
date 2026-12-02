<script lang="ts">
  import InfoIcon from '@lucide/svelte/icons/info';
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, type Layout, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import StorageFields from '$lib/components/storage-fields.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /**
   * Modification des réglages de stockage d'un bucket (ADR-0019 §3). Seul le mode « nouveaux blobs seulement »
   * existe pour l'instant : l'existant reste en place. onsaved reçoit le bucket à jour.
   */
  let {
    open = $bindable(false),
    bucket,
    onsaved,
  }: { open?: boolean; bucket: Bucket; onsaved: (bucket: Bucket) => unknown } = $props();

  let layouts = $state<Layout[]>([]);
  let layout = $state('');
  let location = $state('');
  let valid = $state(true);
  let busy = $state(false);

  let driverLayout = $state<string | undefined>();

  /** Stratégies disponibles, et celle du driver du bucket (affichée pour l'option « celle du driver »). */
  async function loadChoices(): Promise<void> {
    const driver = bucket.driver ?? '';
    const [available, instance] = await Promise.all([
      attempt(() => api.GET('/api/v1/layouts')),
      attempt(() => api.GET('/api/v1/drivers/{id}', { params: { path: { id: driver } } })),
    ]);
    for (const result of [available, instance]) {
      if (result?.error) {
        notifyProblem(result.error, result.response);
      }
    }
    layouts = available?.data?.layouts ?? [];
    driverLayout = instance?.data?.defaultLayout;
  }

  async function save(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    busy = true;
    try {
      const body = { layout: layout || undefined, location: location.trim(), migration: 'NEW_BLOBS_ONLY' as const };
      const result = await attempt(() =>
        api.PUT('/api/v1/buckets/{name}/storage', { params: { path: { name: bucket.name ?? '' } }, body }),
      );
      if (!result?.data) {
        if (result) {
          notifyProblem(result.error, result.response);
        }
        return;
      }

      const changed = result.data.storage?.revision !== bucket.storage?.revision;
      toast.success(changed ? i18n.t.storage.saved : i18n.t.storage.unchanged);
      open = false;
      await onsaved(result.data);
    } finally {
      busy = false;
    }
  }

  // Valeurs actuelles du bucket à chaque ouverture.
  $effect(() => {
    if (open) {
      untrack(() => {
        layout = bucket.storage?.layoutFromDriver ? '' : (bucket.storage?.layout ?? '');
        location = bucket.storage?.location ?? '';
        loadChoices();
      });
    }
  });
</script>

<Dialog.Root bind:open>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{i18n.t.storage.editTitle}</Dialog.Title>
    </Dialog.Header>
    <form class="grid gap-4" onsubmit={save}>
      <StorageFields bind:layout bind:location bind:valid {layouts} {driverLayout} />
      <p class="bg-muted/60 text-muted-foreground flex gap-2 rounded-lg p-3 text-sm">
        <InfoIcon class="mt-0.5 size-4 shrink-0" />
        {i18n.t.storage.newBlobsOnly}
      </p>
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (open = false)} disabled={busy}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy || !valid}>{i18n.t.storage.save}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
