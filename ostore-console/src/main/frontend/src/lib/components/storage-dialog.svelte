<script lang="ts">
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, type Layout, type StorageMigrationMode, api } from '$lib/api/client';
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
  let migration = $state<StorageMigrationMode>('NEW_BLOBS_ONLY');

  /** Modes proposés ; « à l'accès » arrive avec T4.13. */
  const MODES: readonly StorageMigrationMode[] = ['NEW_BLOBS_ONLY', 'FULL'];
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
      const body = { layout: layout || undefined, location: location.trim(), migration };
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
        migration = 'NEW_BLOBS_ONLY';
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
      <fieldset class="grid gap-2">
        <legend class="text-sm font-medium">{i18n.t.storage.existingBlobs}</legend>
        {#each MODES as mode (mode)}
          <label
            class="has-checked:border-primary has-checked:bg-primary/5 flex cursor-pointer gap-3 rounded-lg border p-3 text-sm"
          >
            <input type="radio" name="migration" value={mode} bind:group={migration} class="accent-primary mt-0.5" />
            <span>
              <span class="font-medium">{i18n.t.storage.modes[mode]}</span>
              <span class="text-muted-foreground block">{i18n.t.storage.modeHints[mode]}</span>
            </span>
          </label>
        {/each}
      </fieldset>
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (open = false)} disabled={busy}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy || !valid}>{i18n.t.storage.save}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
