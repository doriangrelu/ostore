<script lang="ts">
  import { resolve } from '$app/paths';
  import { onMount } from 'svelte';
  import { type TransactionStatus, type TransactionSummary, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import TransactionStatusBadge from '$lib/components/transaction-status-badge.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n, transactionStatusLabel } from '$lib/i18n/i18n.svelte';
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

  onMount(() => load(true));
</script>

<h1 class="text-2xl font-semibold">{i18n.t.transactions.title}</h1>

<form class="flex flex-wrap items-end gap-2" onsubmit={filter}>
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
  <p class="text-muted-foreground">{i18n.t.transactions.empty}</p>
{:else}
  <Table.Root>
    <Table.Header>
      <Table.Row>
        <Table.Head>{i18n.t.transactions.reference}</Table.Head>
        <Table.Head>{i18n.t.common.status}</Table.Head>
        <Table.Head>{i18n.t.common.createdAt}</Table.Head>
        <Table.Head>{i18n.t.transactions.expiresAt}</Table.Head>
        <Table.Head>{i18n.t.transactions.closedAt}</Table.Head>
      </Table.Row>
    </Table.Header>
    <Table.Body>
      {#each transactions as transaction (transaction.id)}
        <Table.Row>
          <Table.Cell class="max-w-xs truncate">
            <a
              class="font-medium hover:underline"
              href={resolve('/transactions/[id]', { id: transaction.id ?? '' })}
            >
              {transaction.reference || i18n.t.transactions.noReference}
            </a>
          </Table.Cell>
          <Table.Cell><TransactionStatusBadge status={transaction.status} /></Table.Cell>
          <Table.Cell>{formatDateTime(transaction.createdAt, i18n.locale)}</Table.Cell>
          <Table.Cell>{formatDateTime(transaction.expiresAt, i18n.locale)}</Table.Cell>
          <Table.Cell>{formatDateTime(transaction.closedAt, i18n.locale)}</Table.Cell>
        </Table.Row>
      {/each}
    </Table.Body>
  </Table.Root>
  {#if nextToken}
    <Button variant="outline" class="self-start" disabled={loading} onclick={() => load(false)}>
      {i18n.t.common.loadMore}
    </Button>
  {/if}
{/if}
