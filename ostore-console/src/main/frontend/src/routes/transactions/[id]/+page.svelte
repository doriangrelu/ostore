<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
  import ArrowLeftRightIcon from '@lucide/svelte/icons/arrow-left-right';
  import FileIcon from '@lucide/svelte/icons/file';
  import CheckIcon from '@lucide/svelte/icons/check';
  import ClockIcon from '@lucide/svelte/icons/clock';
  import UndoIcon from '@lucide/svelte/icons/undo-2';
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type ObjectSummary, type Problem, type Transaction, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import ActorName from '$lib/components/actor-name.svelte';
  import ConfirmDialog from '$lib/components/confirm-dialog.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import ExtendDialog from '$lib/components/extend-dialog.svelte';
  import ObjectsTable from '$lib/components/objects-table.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import TransactionStatusBadge from '$lib/components/transaction-status-badge.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { identity } from '$lib/identity.svelte';

  /** Taille d'une page d'objets. */
  const PAGE_SIZE = 50;

  const id = $derived(page.params.id ?? '');

  let transaction = $state<Transaction | undefined>();
  let objects = $state<ObjectSummary[] | undefined>();
  let nextToken = $state<string | undefined>();
  let loadingObjects = $state(false);
  let confirmCommit = $state(false);
  let confirmRollback = $state(false);
  let extending = $state(false);

  /** Numéro du dernier chargement d'objets : la réponse d'un chargement dépassé est ignorée. */
  let generation = 0;

  const open = $derived(transaction?.status === 'OPEN');

  async function loadTransaction(): Promise<void> {
    const requested = id;
    const result = await attempt(() => api.GET('/api/v1/transactions/{id}', { params: { path: { id: requested } } }));
    if (requested !== id) {
      // Réponse d'une transaction quittée entre-temps : ignorée.
      return;
    }
    if (result?.data) {
      transaction = result.data;
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  async function loadObjects(reset: boolean): Promise<void> {
    const request = ++generation;
    const query = { limit: PAGE_SIZE, continuationToken: reset ? undefined : nextToken };

    loadingObjects = true;
    const result = await attempt(() =>
      api.GET('/api/v1/transactions/{id}/objects', { params: { path: { id }, query } }),
    );
    if (request !== generation) {
      // Chargement dépassé : autre transaction, ou liste rechargée après une action.
      return;
    }

    loadingObjects = false;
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

  /** Applique une action de fin ou de prolongation, puis recharge les objets (leur statut a pu changer). */
  async function act(
    call: () => Promise<{ data?: Transaction; error?: Problem; response: Response }>,
    success: string,
  ): Promise<boolean> {
    const requested = id;
    const result = await attempt(call);
    if (!result || requested !== id) {
      return false;
    }
    if (!result.data) {
      notifyProblem(result.error, result.response);
      // L'état a pu changer côté serveur (échéance dépassée, action concurrente) : on le relit, objets compris.
      await Promise.all([loadTransaction(), loadObjects(true)]);
      return false;
    }

    toast.success(success);
    transaction = result.data;
    await loadObjects(true);
    return true;
  }

  const path = $derived({ params: { path: { id } } });

  function commit(): Promise<boolean> {
    return act(() => api.POST('/api/v1/transactions/{id}/commit', path), i18n.t.transactions.committed);
  }

  function rollback(): Promise<boolean> {
    return act(() => api.POST('/api/v1/transactions/{id}/rollback', path), i18n.t.transactions.rolledBack);
  }

  function extend(ttl: string): Promise<boolean> {
    return act(
      () => api.POST('/api/v1/transactions/{id}/extend', { ...path, body: { ttl } }),
      i18n.t.transactions.extended,
    );
  }

  function objectHref(objectId: string): string {
    return `${resolve('/objects/[id]', { id: objectId })}?transaction=${encodeURIComponent(id)}`;
  }

  $effect(() => {
    if (!id) {
      return;
    }
    untrack(() => {
      transaction = undefined;
      objects = undefined;
      loadTransaction();
      loadObjects(true);
    });
  });
</script>

<PageHeader
  icon={ArrowLeftRightIcon}
  title={transaction?.reference || i18n.t.transactions.noReference}
  description={i18n.t.transactions.title}
>
  {#snippet back()}
    <Button variant="ghost" size="icon" href={resolve('/transactions')} aria-label={i18n.t.common.back}>
      <ArrowLeftIcon />
    </Button>
  {/snippet}
  {#snippet badge()}
    {#if transaction}<TransactionStatusBadge status={transaction.status} />{/if}
  {/snippet}
  {#snippet actions()}
    {#if open && identity.can('WRITE')}
      <Button variant="outline" onclick={() => (extending = true)}><ClockIcon />{i18n.t.transactions.extend}</Button>
      <Button variant="destructive" onclick={() => (confirmRollback = true)}>
        <UndoIcon />{i18n.t.transactions.rollback}
      </Button>
      <Button onclick={() => (confirmCommit = true)}><CheckIcon />{i18n.t.transactions.commit}</Button>
    {/if}
  {/snippet}
</PageHeader>

{#if !transaction}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else}
  <Card.Root class="shadow-sm">
    <Card.Content>
      <dl class="grid gap-x-6 gap-y-2 sm:grid-cols-[max-content_1fr]">
        <dt class="text-muted-foreground">{i18n.t.objects.identifier}</dt>
        <dd class="font-mono break-all">{transaction.id}</dd>
        <dt class="text-muted-foreground">{i18n.t.common.createdAt}</dt>
        <dd>{formatDateTime(transaction.createdAt, i18n.locale)}</dd>
        <dt class="text-muted-foreground">{i18n.t.transactions.expiresAt}</dt>
        <dd>{formatDateTime(transaction.expiresAt, i18n.locale)}</dd>
        {#if transaction.closedAt}
          <dt class="text-muted-foreground">{i18n.t.transactions.closedAt}</dt>
          <dd>{formatDateTime(transaction.closedAt, i18n.locale)}</dd>
        {/if}
        {#if transaction.openedBy}
          <dt class="text-muted-foreground">{i18n.t.transactions.openedBy}</dt>
          <dd><ActorName actor={transaction.openedBy} /></dd>
        {/if}
        {#if transaction.lastExtendedBy}
          <dt class="text-muted-foreground">{i18n.t.transactions.lastExtendedBy}</dt>
          <dd><ActorName actor={transaction.lastExtendedBy} /></dd>
        {/if}
        {#if transaction.closedBy}
          <dt class="text-muted-foreground">{i18n.t.transactions.closedBy}</dt>
          <dd><ActorName actor={transaction.closedBy} /></dd>
        {/if}
        <dt class="text-muted-foreground">{i18n.t.transactions.objectCount}</dt>
        <dd>{transaction.objectCount ?? 0}</dd>
      </dl>
    </Card.Content>
  </Card.Root>
{/if}

<h2 class="text-lg font-semibold">{i18n.t.transactions.objects}</h2>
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

<ConfirmDialog
  bind:open={confirmCommit}
  title={i18n.t.transactions.commitTitle}
  description={i18n.t.transactions.commitText}
  confirmLabel={i18n.t.transactions.commit}
  destructive={false}
  onconfirm={commit}
/>
<ConfirmDialog
  bind:open={confirmRollback}
  title={i18n.t.transactions.rollbackTitle}
  description={i18n.t.transactions.rollbackText}
  confirmLabel={i18n.t.transactions.rollback}
  onconfirm={rollback}
/>
<ExtendDialog bind:open={extending} onextend={extend} />
