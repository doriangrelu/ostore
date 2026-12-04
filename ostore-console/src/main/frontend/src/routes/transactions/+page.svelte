<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import { untrack } from 'svelte';
  import ArrowLeftRightIcon from '@lucide/svelte/icons/arrow-left-right';
  import { type TransactionStatus, type TransactionSummary, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import EmptyState from '$lib/components/empty-state.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import ActorName from '$lib/components/actor-name.svelte';
  import TransactionStatusBadge from '$lib/components/transaction-status-badge.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n, transactionStatusLabel } from '$lib/i18n/i18n.svelte';
  import { identity } from '$lib/identity.svelte';
  import { EXPIRY_WINDOWS, expiresBefore } from '$lib/transactions';

  /** Taille d'une page de transactions. */
  const PAGE_SIZE = 50;

  const STATUSES: readonly TransactionStatus[] = ['OPEN', 'COMMITTED', 'ROLLED_BACK', 'EXPIRED'];

  /** Filtres saisis ; ils ne s'appliquent qu'à la validation du formulaire. */
  let status = $state('');
  let reference = $state('');
  let expiry = $state('');

  /** Filtres de la liste affichée : seuls eux servent aux pages suivantes. */
  let applied = $state<{ status?: TransactionStatus; reference?: string; expiresBefore?: string }>({});

  let transactions = $state<TransactionSummary[] | undefined>();
  let nextToken = $state<string | undefined>();
  let loading = $state(false);

  /** Numéro de la dernière requête : la réponse d'une requête dépassée (autre filtre, autre page) est ignorée. */
  let generation = 0;

  async function load(reset: boolean): Promise<void> {
    const request = ++generation;
    const query = { ...applied, limit: PAGE_SIZE, continuationToken: reset ? undefined : nextToken };

    loading = true;
    const result = await attempt(() => api.GET('/api/v1/transactions', { params: { query } }));
    if (request !== generation) {
      return;
    }

    loading = false;
    if (!result?.data) {
      if (result) {
        notifyProblem(result.error, result.response);
      }
      return;
    }

    const found = result.data.transactions ?? [];
    transactions = reset || !transactions ? found : [...transactions, ...found];
    nextToken = result.data.nextContinuationToken;
  }

  function filter(event: SubmitEvent): void {
    event.preventDefault();
    apply();
  }

  /** Applique les filtres saisis et recharge la première page. */
  function apply(): void {
    if (expiry && !status) {
      // Une échéance n'a de sens que pour une transaction ouverte ; l'API filtre la date quel que soit le statut.
      status = 'OPEN';
    }
    // L'échéance est calculée à la validation : « dans 1 h » part de maintenant.
    applied = {
      status: (status || undefined) as TransactionStatus | undefined,
      reference: reference.trim() || undefined,
      expiresBefore: expiry ? expiresBefore(new Date(), Number(expiry)) : undefined,
    };
    load(true);
  }

  /**
   * Filtres de départ lus dans l'adresse (lien « voir tout » du tableau de bord) : ?status=OPEN&expiresWithin=60.
   * Une valeur inconnue est ignorée.
   */
  function filtersFromUrl(): void {
    const params = page.url.searchParams;
    const fromUrl = params.get('status') ?? '';
    const windowParam = params.get('expiresWithin') ?? '';
    status = STATUSES.includes(fromUrl as TransactionStatus) ? fromUrl : '';
    expiry = EXPIRY_WINDOWS.some((minutes) => String(minutes) === windowParam) ? windowParam : '';
    reference = params.get('reference') ?? '';
  }

  // À l'affichage de la page, et à chaque navigation vers elle (lien du menu ou du tableau de bord), les filtres
  // reprennent ceux de l'adresse. Pas afterNavigate : la page n'est montée qu'une fois l'identité chargée, après la
  // première navigation, qu'elle manquerait.
  $effect(() => {
    void page.url.search;
    untrack(() => {
      filtersFromUrl();
      apply();
    });
  });
</script>

<PageHeader icon={ArrowLeftRightIcon} title={i18n.t.transactions.title} description={i18n.t.transactions.subtitle} />

<form class="bg-card flex flex-wrap items-end gap-3 rounded-xl border p-3 shadow-sm" onsubmit={filter}>
  <div class="grid gap-1">
    <Label for="filter-status">{i18n.t.transactions.statusFilter}</Label>
    <Select.Root type="single" bind:value={status}>
      <Select.Trigger id="filter-status" class="w-44">
        {status ? transactionStatusLabel(status) : i18n.t.transactions.anyStatus}
      </Select.Trigger>
      <Select.Content>
        <Select.Item value="" label={i18n.t.transactions.anyStatus} />
        {#each STATUSES as value (value)}
          <Select.Item {value} label={transactionStatusLabel(value)} />
        {/each}
      </Select.Content>
    </Select.Root>
  </div>
  <div class="grid gap-1">
    <Label for="filter-expiry">{i18n.t.transactions.expiryFilter}</Label>
    <Select.Root type="single" bind:value={expiry}>
      <Select.Trigger id="filter-expiry" class="w-44">
        {expiry ? i18n.t.transactions.expiresWithin(Number(expiry)) : i18n.t.transactions.anyExpiry}
      </Select.Trigger>
      <Select.Content>
        <Select.Item value="" label={i18n.t.transactions.anyExpiry} />
        {#each EXPIRY_WINDOWS as minutes (minutes)}
          <Select.Item value={String(minutes)} label={i18n.t.transactions.expiresWithin(minutes)} />
        {/each}
      </Select.Content>
    </Select.Root>
  </div>
  <div class="grid gap-1">
    <Label for="filter-reference">{i18n.t.transactions.reference}</Label>
    <Input
      id="filter-reference"
      class="w-56"
      placeholder={i18n.t.transactions.referenceFilter}
      bind:value={reference}
    />
  </div>
  <Button type="submit" variant="outline" disabled={loading}>{i18n.t.transactions.apply}</Button>
</form>

{#if transactions === undefined}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else if transactions.length === 0}
  <EmptyState icon={ArrowLeftRightIcon} text={i18n.t.transactions.empty} />
{:else}
  <TableCard>
    <Table.Root>
      <Table.Header>
        <Table.Row>
          <Table.Head>{i18n.t.transactions.reference}</Table.Head>
          <Table.Head>{i18n.t.common.id}</Table.Head>
          <Table.Head>{i18n.t.common.status}</Table.Head>
          <Table.Head>{i18n.t.common.createdAt}</Table.Head>
          <Table.Head>{i18n.t.transactions.expiresAt}</Table.Head>
          <Table.Head>{i18n.t.transactions.closedAt}</Table.Head>
          {#if identity.securityEnabled}
            <Table.Head>{i18n.t.transactions.openedBy}</Table.Head>
          {/if}
        </Table.Row>
      </Table.Header>
      <Table.Body>
        {#each transactions as transaction (transaction.id)}
          <Table.Row>
            <Table.Cell class="max-w-xs truncate">
              <a
                class="text-primary font-medium hover:underline"
                href={resolve('/transactions/[id]', { id: transaction.id ?? '' })}
              >
                {transaction.reference || i18n.t.transactions.noReference}
              </a>
            </Table.Cell>
            <Table.Cell><ResourceId id={transaction.id} /></Table.Cell>
            <Table.Cell><TransactionStatusBadge status={transaction.status} /></Table.Cell>
            <Table.Cell>{formatDateTime(transaction.createdAt, i18n.locale)}</Table.Cell>
            <Table.Cell>{formatDateTime(transaction.expiresAt, i18n.locale)}</Table.Cell>
            <Table.Cell>{formatDateTime(transaction.closedAt, i18n.locale)}</Table.Cell>
            {#if identity.securityEnabled}
              <Table.Cell><ActorName actor={transaction.openedBy} /></Table.Cell>
            {/if}
          </Table.Row>
        {/each}
      </Table.Body>
    </Table.Root>
  </TableCard>
  {#if nextToken}
    <Button variant="outline" class="self-start" disabled={loading} onclick={() => load(false)}>
      {i18n.t.common.loadMore}
    </Button>
  {/if}
{/if}
