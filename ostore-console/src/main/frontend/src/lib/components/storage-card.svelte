<script lang="ts">
  import FolderTreeIcon from '@lucide/svelte/icons/folder-tree';
  import PencilIcon from '@lucide/svelte/icons/pencil';
  import RotateCwIcon from '@lucide/svelte/icons/rotate-cw';
  import { onDestroy, untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, type StorageStatus, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import StorageDialog from '$lib/components/storage-dialog.svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /**
   * Réglages de stockage d'un bucket et progression de leur migration (ADR-0019 §3), relue toutes les 2 s tant
   * qu'il reste des blobs à déplacer. onchanged suit un changement de réglages (le bucket est à relire).
   */
  let { bucket, onchanged }: { bucket: Bucket; onchanged: () => unknown } = $props();

  /** Intervalle de relecture pendant une migration. */
  const POLL_MS = 2000;

  let status = $state<StorageStatus | undefined>();
  let editing = $state(false);
  let timer: ReturnType<typeof setTimeout> | undefined;
  let destroyed = false;
  /** Numéro du dernier chargement : la réponse d'un chargement dépassé ne relance pas la relecture. */
  let generation = 0;

  const migration = $derived(status?.migration);
  const running = $derived(migration?.mode === 'FULL' && !migration.finishedAt);
  /** Migration à l'accès : jamais terminée, elle déplace les blobs au fil des lectures. */
  const onAccess = $derived(migration?.mode === 'ON_ACCESS');
  const done = $derived((migration?.moved ?? 0) + (migration?.failed ?? 0));
  const total = $derived(done + (migration?.pending ?? 0));

  async function load(): Promise<void> {
    clearTimeout(timer);
    const request = ++generation;
    const name = bucket.name ?? '';
    const result = await attempt(() => api.GET('/api/v1/buckets/{name}/storage', { params: { path: { name } } }));
    if (destroyed || request !== generation) {
      return;
    }
    if (result?.data) {
      status = result.data;
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
    const pending = (status?.migration?.pending ?? 0) > 0;
    if ((status?.migration?.mode === 'FULL' && !status.migration.finishedAt) || pending) {
      timer = setTimeout(load, POLL_MS);
    }
  }

  /** Relance la migration dans son mode, vers les réglages actuels (reprend aussi les blobs en échec). */
  async function retry(): Promise<void> {
    const storage = bucket.storage;
    const body = {
      layout: storage?.layoutFromDriver ? undefined : storage?.layout,
      location: storage?.location ?? '',
      migration: migration?.mode ?? ('FULL' as const),
    };
    const result = await attempt(() =>
      api.PUT('/api/v1/buckets/{name}/storage', { params: { path: { name: bucket.name ?? '' } }, body }),
    );
    if (result?.error) {
      notifyProblem(result.error, result.response);
      return;
    }
    if (result) {
      toast.success(i18n.t.storage.retried);
      await load();
    }
  }

  async function saved(): Promise<void> {
    await onchanged();
    await load();
  }

  $effect(() => {
    void bucket.name;
    untrack(load);
  });

  onDestroy(() => {
    destroyed = true;
    clearTimeout(timer);
  });
</script>

<Card.Root class="shadow-sm">
  <Card.Header class="flex flex-row flex-wrap items-center gap-2">
    <Card.Title class="mr-auto flex items-center gap-2">
      <FolderTreeIcon class="text-primary size-4" />{i18n.t.storage.title}
    </Card.Title>
    <Button variant="outline" size="sm" onclick={() => (editing = true)}>
      <PencilIcon />{i18n.t.storage.edit}
    </Button>
  </Card.Header>
  <Card.Content class="grid gap-4">
    <dl class="grid gap-x-8 gap-y-2 text-sm sm:grid-cols-3">
      <div>
        <dt class="text-muted-foreground text-xs">{i18n.t.storage.layout}</dt>
        <dd class="font-mono">
          {bucket.storage?.layoutFromDriver
            ? i18n.t.storage.layoutFromDriver(bucket.storage?.layout ?? '—')
            : bucket.storage?.layout}
        </dd>
      </div>
      <div>
        <dt class="text-muted-foreground text-xs">{i18n.t.storage.location}</dt>
        <dd class="font-mono break-all">{bucket.storage?.location || i18n.t.storage.root}</dd>
      </div>
      <div>
        <dt class="text-muted-foreground text-xs">{i18n.t.storage.revision}</dt>
        <dd class="tabular-nums">{bucket.storage?.revision ?? 0}</dd>
      </div>
    </dl>

    {#if migration && migration.mode !== 'NEW_BLOBS_ONLY'}
      <div class="grid gap-2 rounded-lg border p-3 text-sm">
        <div class="flex flex-wrap items-center gap-2">
          <span class="font-medium">{i18n.t.storage.migration}</span>
          {#if onAccess}
            <Badge variant="info">{i18n.t.storage.migrationOnAccess}</Badge>
          {:else}
            <Badge variant={running ? 'info' : migration.failed ? 'warning' : 'success'}>
              {running ? i18n.t.storage.migrationRunning(migration.pending ?? 0) : i18n.t.storage.migrationDone}
            </Badge>
          {/if}
          <span class="text-muted-foreground text-xs">
            {i18n.t.storage.since(formatDateTime(migration.startedAt, i18n.locale))}
          </span>
          {#if !running && (migration.failed ?? 0) > 0}
            <Button variant="outline" size="sm" class="ml-auto" onclick={retry}>
              <RotateCwIcon />{i18n.t.storage.retry}
            </Button>
          {/if}
        </div>
        {#if !onAccess}
        <div
          class="bg-muted h-2 overflow-hidden rounded-full"
          role="progressbar"
          aria-label={i18n.t.storage.migration}
          aria-valuemin={0}
          aria-valuemax={Math.max(total, 1)}
          aria-valuenow={total === 0 ? 1 : done}
          aria-valuetext={i18n.t.storage.progress(done, total)}
        >
          <div class="bg-primary h-full rounded-full transition-all" style:width="{total === 0 ? 100 : (done / total) * 100}%"></div>
        </div>
        {/if}
        <dl class="text-muted-foreground flex flex-wrap gap-x-6 gap-y-1 text-xs">
          <div class="flex gap-1.5"><dt>{i18n.t.storage.moved}</dt><dd class="text-foreground tabular-nums">{migration.moved}</dd></div>
          <div class="flex gap-1.5"><dt>{i18n.t.storage.pending}</dt><dd class="text-foreground tabular-nums">{migration.pending}</dd></div>
          {#if (migration.failed ?? 0) > 0}
            <div class="flex gap-1.5"><dt>{i18n.t.storage.failed}</dt><dd class="text-warning tabular-nums">{migration.failed}</dd></div>
          {/if}
        </dl>
      </div>
    {/if}
  </Card.Content>
</Card.Root>

<StorageDialog bind:open={editing} {bucket} onsaved={saved} />
