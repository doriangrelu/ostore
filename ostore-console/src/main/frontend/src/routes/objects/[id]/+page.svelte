<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
  import CopyIcon from '@lucide/svelte/icons/copy';
  import DownloadIcon from '@lucide/svelte/icons/download';
  import FileIcon from '@lucide/svelte/icons/file';
  import RefreshCwIcon from '@lucide/svelte/icons/refresh-cw';
  import TagIcon from '@lucide/svelte/icons/tag';
  import Trash2Icon from '@lucide/svelte/icons/trash-2';
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type ObjectDetails, api, contentUrl } from '$lib/api/client';
  import { type ContentUpload, type UploadControl, replaceObject } from '$lib/api/objects';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import ConfirmDialog from '$lib/components/confirm-dialog.svelte';
  import ContentDialog from '$lib/components/content-dialog.svelte';
  import CopyDialog from '$lib/components/copy-dialog.svelte';
  import BlobLocationCard from '$lib/components/blob-location-card.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import ObjectStatusBadge from '$lib/components/object-status-badge.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime, formatSize } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { identity } from '$lib/identity.svelte';

  const id = $derived(page.params.id ?? '');
  // L'objet ne connaît pas son bucket : la liste d'où l'on vient le passe dans l'adresse, pour y revenir.
  const bucket = $derived(page.url.searchParams.get('bucket') ?? undefined);
  // Venue d'une transaction : on lit la version en attente de cette transaction, en lecture seule (son contenu ne se
  // lit qu'avec l'en-tête de transaction, qu'un lien de téléchargement ne peut pas envoyer).
  const transactionId = $derived(page.url.searchParams.get('transaction') ?? undefined);
  const backHref = $derived.by(() => {
    if (transactionId) {
      return resolve('/transactions/[id]', { id: transactionId });
    }
    return bucket ? resolve('/buckets/[name]', { name: bucket }) : resolve('/buckets');
  });

  let object = $state<ObjectDetails | undefined>();
  // Version en attente lue dans sa transaction : rien à télécharger ni à modifier hors de la transaction ; une fois
  // validée, la fiche redevient complète. Hors transaction, un objet nouveau en attente reste téléchargeable.
  const readOnly = $derived(transactionId !== undefined && object?.status === 'PENDING');
  let replacing = $state(false);
  let copying = $state(false);
  let confirmDelete = $state(false);

  async function load(): Promise<void> {
    const requested = id;
    const requestedTransaction = transactionId;
    const header = { 'X-OStore-Transaction-Id': requestedTransaction };
    const result = await attempt(() =>
      api.GET('/api/v1/objects/{id}', { params: { path: { id: requested }, header } }),
    );
    if (requested !== id || requestedTransaction !== transactionId) {
      // Réponse d'un objet (ou d'une version) quitté entre-temps : ignorée.
      return;
    }
    if (result?.data) {
      object = result.data;
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  async function replace(content: ContentUpload, control: UploadControl): Promise<boolean> {
    const result = await attempt(() => replaceObject(id, content, control));
    if (!result) {
      return false;
    }
    if (result.error) {
      notifyProblem(result.error, result.response);
      return false;
    }

    toast.success(i18n.t.objects.replaced);
    object = result.data;
    return true;
  }

  async function remove(): Promise<void> {
    const result = await attempt(() => api.DELETE('/api/v1/objects/{id}', { params: { path: { id } } }));
    if (result?.error) {
      notifyProblem(result.error, result.response);
    } else if (result) {
      toast.success(i18n.t.objects.deleted);
      await goto(backHref);
    }
  }

  // Rechargement quand l'objet ou la transaction de lecture change dans l'adresse.
  $effect(() => {
    if (!id) {
      return;
    }
    void transactionId;
    untrack(() => {
      object = undefined;
      load();
    });
  });
</script>

<PageHeader icon={FileIcon} title={object?.name || i18n.t.common.noName} description={i18n.t.objects.details}>
  {#snippet back()}
    <Button variant="ghost" size="icon" href={backHref} aria-label={i18n.t.common.back}>
      <ArrowLeftIcon />
    </Button>
  {/snippet}
  {#snippet badge()}
    {#if object}<ObjectStatusBadge status={object.status} />{/if}
  {/snippet}
  {#snippet actions()}
    {#if object && !readOnly}
      <!-- Pièce jointe : le navigateur enregistre le fichier, la console ne l'affiche pas (ADR-0017 §4). -->
      <Button variant="outline" href={contentUrl(id)} download={object.name || id}>
        <DownloadIcon />{i18n.t.objects.download}
      </Button>
      {#if identity.can('WRITE')}
        <Button variant="outline" onclick={() => (replacing = true)}><RefreshCwIcon />{i18n.t.objects.replace}</Button>
        <Button variant="outline" onclick={() => (copying = true)}><CopyIcon />{i18n.t.objects.copy}</Button>
        <Button variant="destructive" onclick={() => (confirmDelete = true)}>
          <Trash2Icon />{i18n.t.common.delete}
        </Button>
      {/if}
    {/if}
  {/snippet}
</PageHeader>

{#if !object}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else}
  {#if readOnly}
    <p class="border-warning/30 bg-warning/10 text-warning rounded-lg border px-3 py-2 text-sm">
      {i18n.t.objects.pendingVersion}
    </p>
  {/if}
  <Card.Root class="shadow-sm">
    <Card.Header>
      <Card.Title>{i18n.t.objects.details}</Card.Title>
    </Card.Header>
    <Card.Content>
      <dl class="grid gap-x-6 gap-y-2 sm:grid-cols-[max-content_1fr]">
        <dt class="text-muted-foreground">{i18n.t.objects.identifier}</dt>
        <dd class="font-mono text-sm break-all">{object.id}</dd>
        <dt class="text-muted-foreground">{i18n.t.common.status}</dt>
        <dd><ObjectStatusBadge status={object.status} /></dd>
        <dt class="text-muted-foreground">{i18n.t.common.size}</dt>
        <dd>{formatSize(object.size ?? 0, i18n.locale)}</dd>
        <dt class="text-muted-foreground">{i18n.t.objects.contentType}</dt>
        <dd>{object.contentType}</dd>
        <dt class="text-muted-foreground">{i18n.t.objects.etag}</dt>
        <dd class="font-mono text-sm break-all">{object.etag}</dd>
        <dt class="text-muted-foreground">{i18n.t.common.createdAt}</dt>
        <dd>{formatDateTime(object.createdAt, i18n.locale)}</dd>
        <dt class="text-muted-foreground">{i18n.t.common.updatedAt}</dt>
        <dd>{formatDateTime(object.updatedAt, i18n.locale)}</dd>
        {#if object.transactionId}
          <dt class="text-muted-foreground">{i18n.t.objects.transaction}</dt>
          <dd class="font-mono text-sm break-all">{object.transactionId}</dd>
        {/if}
      </dl>
    </Card.Content>
  </Card.Root>

  {#if identity.can('ADMIN')}
    <BlobLocationCard {id} {transactionId} version={`${object.etag}|${object.updatedAt}`} />
  {/if}

  <h2 class="text-lg font-semibold">{i18n.t.objects.metadata}</h2>
  {#if Object.keys(object.metadata ?? {}).length === 0}
    <EmptyState icon={TagIcon} text={i18n.t.objects.noMetadata} />
  {:else}
    <TableCard>
      <Table.Root>
        <Table.Body>
          {#each Object.entries(object.metadata ?? {}) as [key, value] (key)}
            <Table.Row>
              <Table.Cell class="text-primary w-0 font-mono text-sm whitespace-nowrap">{key}</Table.Cell>
              <Table.Cell class="break-all">{value}</Table.Cell>
            </Table.Row>
          {/each}
        </Table.Body>
      </Table.Root>
    </TableCard>
  {/if}

  <ContentDialog
    bind:open={replacing}
    title={i18n.t.objects.replaceTitle}
    submitLabel={i18n.t.objects.replace}
    initialName={object.name ?? ''}
    initialMetadata={object.metadata ?? {}}
    onsubmit={replace}
  />
  <CopyDialog bind:open={copying} {id} sourceBucket={bucket} />
{/if}

<ConfirmDialog
  bind:open={confirmDelete}
  title={i18n.t.objects.deleteTitle}
  description={i18n.t.objects.deleteText}
  confirmLabel={i18n.t.common.delete}
  onconfirm={remove}
/>
