<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
  import CalendarIcon from '@lucide/svelte/icons/calendar';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import FileIcon from '@lucide/svelte/icons/file';
  import FolderTreeIcon from '@lucide/svelte/icons/folder-tree';
  import HardDriveIcon from '@lucide/svelte/icons/hard-drive';
  import PencilIcon from '@lucide/svelte/icons/pencil';
  import SearchIcon from '@lucide/svelte/icons/search';
  import ServerIcon from '@lucide/svelte/icons/server';
  import Trash2Icon from '@lucide/svelte/icons/trash-2';
  import UploadIcon from '@lucide/svelte/icons/upload';
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, type ObjectSummary, api } from '$lib/api/client';
  import { type ContentUpload, uploadObject } from '$lib/api/objects';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import ConfirmDialog from '$lib/components/confirm-dialog.svelte';
  import ContentDialog from '$lib/components/content-dialog.svelte';
  import DriverBadge from '$lib/components/driver-badge.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import ObjectsTable from '$lib/components/objects-table.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import StatCard from '$lib/components/stat-card.svelte';
  import StorageDialog from '$lib/components/storage-dialog.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { formatDateTime, formatSize } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Taille d'une page d'objets. */
  const PAGE_SIZE = 50;

  const name = $derived(page.params.name ?? '');

  let bucket = $state<Bucket | undefined>();
  let objects = $state<ObjectSummary[] | undefined>();
  let nextToken = $state<string | undefined>();
  /** Filtre saisi, et filtre appliqué : seul ce dernier sert aux pages suivantes et aux rechargements. */
  let prefix = $state('');
  let appliedPrefix = $state('');
  let loadingObjects = $state(false);
  let uploading = $state(false);
  let confirmDelete = $state(false);
  let editingStorage = $state(false);

  async function loadBucket(): Promise<void> {
    const requested = name;
    const result = await attempt(() => api.GET('/api/v1/buckets/{name}', { params: { path: { name: requested } } }));
    if (requested !== name) {
      // Réponse d'un bucket quitté entre-temps : ignorée.
      return;
    }
    if (result?.data) {
      bucket = result.data;
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  /** Charge la première page (reset) ou la suivante, filtrée par début de nom. */
  async function loadObjects(reset: boolean): Promise<void> {
    const requested = name;
    const query = {
      namePrefix: appliedPrefix || undefined,
      limit: PAGE_SIZE,
      continuationToken: reset ? undefined : nextToken,
    };

    loadingObjects = true;
    const result = await attempt(() =>
      api.GET('/api/v1/buckets/{bucket}/objects', { params: { path: { bucket: requested }, query } }),
    ).finally(() => (loadingObjects = false));
    if (requested !== name) {
      return;
    }
    if (!result?.data) {
      if (result) {
        notifyProblem(result.error, result.response);
      }
      return;
    }

    const found = result.data.objects ?? [];
    objects = reset || !objects ? found : [...objects, ...found];
    nextToken = result.data.nextContinuationToken;
  }

  function filter(event: SubmitEvent): void {
    event.preventDefault();
    appliedPrefix = prefix.trim();
    loadObjects(true);
  }

  function objectHref(objectId: string): string {
    return `${resolve('/objects/[id]', { id: objectId })}?bucket=${encodeURIComponent(name)}`;
  }

  async function upload(content: ContentUpload): Promise<boolean> {
    const result = await attempt(() => uploadObject(name, content));
    if (!result) {
      return false;
    }
    if (result.error) {
      notifyProblem(result.error, result.response);
      return false;
    }

    toast.success(i18n.t.objects.uploaded);
    await Promise.all([loadBucket(), loadObjects(true)]);
    return true;
  }

  async function removeBucket(): Promise<void> {
    const result = await attempt(() => api.DELETE('/api/v1/buckets/{name}', { params: { path: { name } } }));
    if (result?.error) {
      notifyProblem(result.error, result.response);
    } else if (result) {
      toast.success(i18n.t.buckets.deleted(name));
      await goto(resolve('/buckets'));
    }
  }

  // Rechargement à chaque changement de bucket dans l'adresse, et seulement alors (untrack : le filtre saisi ne
  // relance rien avant d'être validé).
  $effect(() => {
    if (!name) {
      return;
    }
    untrack(() => {
      bucket = undefined;
      objects = undefined;
      prefix = '';
      appliedPrefix = '';
      loadBucket();
      loadObjects(true);
    });
  });
</script>

<PageHeader icon={DatabaseIcon} title={name} description={i18n.t.buckets.title}>
  {#snippet back()}
    <Button variant="ghost" size="icon" href={resolve('/buckets')} aria-label={i18n.t.common.back}>
      <ArrowLeftIcon />
    </Button>
  {/snippet}
  {#snippet badge()}
    {#if bucket}
      <DriverBadge driver={bucket.driver} type={bucket.driverType} />
      <ResourceId id={bucket.id} />
    {/if}
  {/snippet}
  {#snippet actions()}
    <Button onclick={() => (uploading = true)}><UploadIcon />{i18n.t.objects.upload}</Button>
    <Button variant="destructive" onclick={() => (confirmDelete = true)}><Trash2Icon />{i18n.t.common.delete}</Button>
  {/snippet}
</PageHeader>

{#if bucket}
  <div class="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
    <StatCard icon={FileIcon} label={i18n.t.buckets.objectCount} value={bucket.objectCount ?? 0} />
    <StatCard icon={HardDriveIcon} label={i18n.t.buckets.totalSize} value={formatSize(bucket.totalSize ?? 0, i18n.locale)} />
    <StatCard icon={ServerIcon} label={i18n.t.buckets.driver} value={`${bucket.driver} · ${bucket.driverType ?? '—'}`} />
    <StatCard icon={CalendarIcon} label={i18n.t.common.createdAt} value={formatDateTime(bucket.createdAt, i18n.locale)} />
  </div>
{/if}

{#if bucket}
  <Card.Root class="shadow-sm">
    <Card.Header class="flex flex-row flex-wrap items-center gap-2">
      <Card.Title class="mr-auto flex items-center gap-2"><FolderTreeIcon class="text-primary size-4" />{i18n.t.storage.title}</Card.Title>
      <Button variant="outline" size="sm" onclick={() => (editingStorage = true)}>
        <PencilIcon />{i18n.t.storage.edit}
      </Button>
    </Card.Header>
    <Card.Content>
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
    </Card.Content>
  </Card.Root>
  <StorageDialog bind:open={editingStorage} {bucket} onsaved={loadBucket} />
{/if}

<div class="flex flex-wrap items-center justify-between gap-2">
  <h2 class="text-lg font-semibold">{i18n.t.objects.title}</h2>
  <form class="relative w-full max-w-sm" onsubmit={filter}>
    <SearchIcon class="text-muted-foreground pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2" />
    <Input class="pl-8" placeholder={i18n.t.objects.filter} aria-label={i18n.t.objects.filter} bind:value={prefix} />
  </form>
</div>

{#if objects === undefined}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else if objects.length === 0}
  <EmptyState icon={FileIcon} text={i18n.t.objects.empty} />
{:else}
  <ObjectsTable {objects} href={objectHref} />
  {#if nextToken}
    <Button variant="outline" class="self-start" disabled={loadingObjects} onclick={() => loadObjects(false)}>
      {i18n.t.common.loadMore}
    </Button>
  {/if}
{/if}

<ContentDialog
  bind:open={uploading}
  title={i18n.t.objects.uploadTitle}
  submitLabel={i18n.t.objects.upload}
  onsubmit={upload}
/>

<ConfirmDialog
  bind:open={confirmDelete}
  title={i18n.t.buckets.deleteTitle(name)}
  description={i18n.t.buckets.deleteText}
  confirmLabel={i18n.t.common.delete}
  onconfirm={removeBucket}
/>
