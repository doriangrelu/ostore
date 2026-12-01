<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
  import Trash2Icon from '@lucide/svelte/icons/trash-2';
  import UploadIcon from '@lucide/svelte/icons/upload';
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, type ObjectSummary, api } from '$lib/api/client';
  import { type ContentUpload, uploadObject } from '$lib/api/objects';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import ConfirmDialog from '$lib/components/confirm-dialog.svelte';
  import ContentDialog from '$lib/components/content-dialog.svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime, formatSize } from '$lib/format';
  import { i18n, statusLabel } from '$lib/i18n/i18n.svelte';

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

<div class="flex flex-wrap items-center gap-2">
  <Button variant="ghost" size="icon" href={resolve('/buckets')} aria-label={i18n.t.common.back}>
    <ArrowLeftIcon />
  </Button>
  <h1 class="text-2xl font-semibold break-all">{name}</h1>
  <div class="ml-auto flex gap-2">
    <Button onclick={() => (uploading = true)}><UploadIcon />{i18n.t.objects.upload}</Button>
    <Button variant="destructive" onclick={() => (confirmDelete = true)}><Trash2Icon />{i18n.t.common.delete}</Button>
  </div>
</div>

{#if bucket}
  <div class="grid gap-4 sm:grid-cols-3">
    <Card.Root>
      <Card.Header>
        <Card.Description>{i18n.t.buckets.objectCount}</Card.Description>
        <Card.Title class="text-2xl">{bucket.objectCount ?? 0}</Card.Title>
      </Card.Header>
    </Card.Root>
    <Card.Root>
      <Card.Header>
        <Card.Description>{i18n.t.buckets.totalSize}</Card.Description>
        <Card.Title class="text-2xl">{formatSize(bucket.totalSize ?? 0, i18n.locale)}</Card.Title>
      </Card.Header>
    </Card.Root>
    <Card.Root>
      <Card.Header>
        <Card.Description>{i18n.t.common.createdAt}</Card.Description>
        <Card.Title>{formatDateTime(bucket.createdAt, i18n.locale)}</Card.Title>
      </Card.Header>
    </Card.Root>
  </div>
{/if}

<h2 class="text-lg font-semibold">{i18n.t.objects.title}</h2>
<form class="flex max-w-md gap-2" onsubmit={filter}>
  <Input placeholder={i18n.t.objects.filter} aria-label={i18n.t.objects.filter} bind:value={prefix} />
</form>

{#if objects === undefined}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else if objects.length === 0}
  <p class="text-muted-foreground">{i18n.t.objects.empty}</p>
{:else}
  <Table.Root>
    <Table.Header>
      <Table.Row>
        <Table.Head>{i18n.t.common.name}</Table.Head>
        <Table.Head>{i18n.t.common.size}</Table.Head>
        <Table.Head>{i18n.t.objects.contentType}</Table.Head>
        <Table.Head>{i18n.t.common.status}</Table.Head>
        <Table.Head>{i18n.t.common.updatedAt}</Table.Head>
      </Table.Row>
    </Table.Header>
    <Table.Body>
      {#each objects as object (object.id)}
        <Table.Row>
          <Table.Cell class="max-w-xs truncate">
            <a
              class="font-medium hover:underline"
              href={`${resolve('/objects/[id]', { id: object.id ?? '' })}?bucket=${encodeURIComponent(name)}`}
            >
              {object.name || i18n.t.common.noName}
            </a>
          </Table.Cell>
          <Table.Cell>{formatSize(object.size ?? 0, i18n.locale)}</Table.Cell>
          <Table.Cell>{object.contentType}</Table.Cell>
          <Table.Cell>
            <Badge variant={object.status === 'ACTIVE' ? 'secondary' : 'outline'}>{statusLabel(object.status)}</Badge>
          </Table.Cell>
          <Table.Cell>{formatDateTime(object.updatedAt, i18n.locale)}</Table.Cell>
        </Table.Row>
      {/each}
    </Table.Body>
  </Table.Root>
  {#if nextToken}
    <Button variant="outline" class="self-start" disabled={loadingObjects} onclick={() => loadObjects(false)}>{i18n.t.common.loadMore}</Button>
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
