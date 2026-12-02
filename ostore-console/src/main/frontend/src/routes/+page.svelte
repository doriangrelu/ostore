<script lang="ts">
  import { resolve } from '$app/paths';
  import ArrowLeftRightIcon from '@lucide/svelte/icons/arrow-left-right';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import HourglassIcon from '@lucide/svelte/icons/hourglass';
  import LayoutDashboardIcon from '@lucide/svelte/icons/layout-dashboard';
  import RefreshCwIcon from '@lucide/svelte/icons/refresh-cw';
  import { onMount } from 'svelte';
  import { type TransactionSummary, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import BucketVolumes from '$lib/components/bucket-volumes.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import StatCard from '$lib/components/stat-card.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { COUNT_PAGE_SIZE, countLabel, formatRemaining, soonest } from '$lib/dashboard';
  import { formatDateTime } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { EXPIRY_WINDOWS, expiresBefore } from '$lib/transactions';

  /** Intervalle de l'actualisation automatique des indicateurs. */
  const REFRESH_MS = 30_000;

  /** Nombre d'échéances listées. */
  const SOONEST = 10;

  let bucketNames = $state<string[] | undefined>();
  let open = $state<{ found: number; hasMore: boolean } | undefined>();
  let expiring = $state<{ found: number; hasMore: boolean; soonest: TransactionSummary[] } | undefined>();
  let windowMinutes = $state('60');
  let updatedAt = $state<Date | undefined>();
  let volumesVersion = $state(0);
  let generation = 0;

  /** Échec déjà signalé par l'actualisation automatique : pas un nouveau toast toutes les 30 s tant qu'il dure. */
  let autoFailureReported = false;

  const seeAll = $derived(`${resolve('/transactions')}?status=OPEN&expiresWithin=${windowMinutes}`);

  /** Transactions ouvertes, et d'échéance antérieure à une date si elle est donnée ; une page de 1 000 au plus. */
  function openTransactions(before?: string) {
    const query = { status: 'OPEN' as const, expiresBefore: before, limit: COUNT_PAGE_SIZE };
    return attempt(() => api.GET('/api/v1/transactions', { params: { query } }));
  }

  /**
   * Recharge les indicateurs et les échéances (pas les volumes, plus coûteux : bouton Actualiser seulement).
   * En actualisation automatique (auto), un échec n'est signalé qu'une fois jusqu'au prochain succès.
   */
  async function loadIndicators(auto = false): Promise<void> {
    const request = ++generation;
    const before = expiresBefore(new Date(), Number(windowMinutes));

    const [buckets, opened, near] = await Promise.all([
      attempt(() => api.GET('/api/v1/buckets')),
      openTransactions(),
      openTransactions(before),
    ]);
    if (request !== generation) {
      // Indicateurs dépassés (fenêtre changée, actualisation plus récente) : ignorés.
      return;
    }

    const failure = [buckets, opened, near].find((result) => result?.error);
    if (failure && !(auto && autoFailureReported)) {
      notifyProblem(failure.error, failure.response);
    }
    autoFailureReported = auto && failure !== undefined;
    if (buckets?.data) {
      bucketNames = (buckets.data.buckets ?? []).flatMap((bucket) => (bucket.name ? [bucket.name] : []));
    }
    if (opened?.data) {
      open = { found: opened.data.transactions?.length ?? 0, hasMore: !!opened.data.nextContinuationToken };
    }
    if (near?.data) {
      const transactions = near.data.transactions ?? [];
      expiring = {
        found: transactions.length,
        hasMore: !!near.data.nextContinuationToken,
        soonest: soonest(transactions, SOONEST),
      };
    }
    updatedAt = new Date();
  }

  /** Bouton Actualiser : les volumes suivent la liste des buckets fraîchement relue. */
  async function refreshAll(): Promise<void> {
    await loadIndicators();
    volumesVersion++;
  }

  function onWindowChange(value: string): void {
    windowMinutes = value;
    loadIndicators();
  }

  onMount(() => {
    loadIndicators();
    // Actualisation automatique tant que l'onglet est visible ; une page masquée n'interroge pas le serveur.
    const timer = setInterval(() => {
      if (!document.hidden) {
        loadIndicators(true);
      }
    }, REFRESH_MS);
    // De retour sur l'onglet, les indicateurs sont relus tout de suite plutôt qu'au prochain tic.
    const onVisible = () => {
      if (!document.hidden) {
        loadIndicators(true);
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisible);
    };
  });
</script>

<PageHeader icon={LayoutDashboardIcon} title={i18n.t.dashboard.title} description={i18n.t.dashboard.intro}>
  {#snippet actions()}
    {#if updatedAt}
      <span class="text-muted-foreground self-center text-xs" title={i18n.t.dashboard.autoRefresh}>
        {i18n.t.dashboard.updatedAt(updatedAt.toLocaleTimeString(i18n.locale))}
      </span>
    {/if}
    <Button variant="outline" onclick={refreshAll}><RefreshCwIcon />{i18n.t.dashboard.refresh}</Button>
  {/snippet}
</PageHeader>

<div class="grid gap-4 sm:grid-cols-3">
  <StatCard
    icon={DatabaseIcon}
    label={i18n.t.dashboard.buckets}
    value={bucketNames ? countLabel(bucketNames.length, false, i18n.locale) : '…'}
  />
  <StatCard
    icon={ArrowLeftRightIcon}
    label={i18n.t.dashboard.openTransactions}
    value={open ? countLabel(open.found, open.hasMore, i18n.locale) : '…'}
  />
  <StatCard
    icon={HourglassIcon}
    label={`${i18n.t.dashboard.expiringSoon} (${i18n.t.transactions.expiresWithin(Number(windowMinutes)).toLowerCase()})`}
    value={expiring ? countLabel(expiring.found, expiring.hasMore, i18n.locale) : '…'}
  />
</div>

<Card.Root class="shadow-sm">
  <Card.Header class="flex flex-row flex-wrap items-center gap-3">
    <Card.Title class="mr-auto">{i18n.t.dashboard.soonestTitle}</Card.Title>
    <Select.Root type="single" value={windowMinutes} onValueChange={onWindowChange}>
      <Select.Trigger class="w-40" aria-label={i18n.t.dashboard.window}>
        {i18n.t.transactions.expiresWithin(Number(windowMinutes))}
      </Select.Trigger>
      <Select.Content>
        {#each EXPIRY_WINDOWS as minutes (minutes)}
          <Select.Item value={String(minutes)} label={i18n.t.transactions.expiresWithin(minutes)} />
        {/each}
      </Select.Content>
    </Select.Root>
    <Button variant="outline" href={seeAll}>{i18n.t.dashboard.seeAll}</Button>
  </Card.Header>
  <Card.Content>
    {#if expiring === undefined}
      <p class="text-muted-foreground text-sm">{i18n.t.common.loading}</p>
    {:else if expiring.soonest.length === 0}
      <EmptyState icon={HourglassIcon} text={i18n.t.dashboard.noneExpiring} />
    {:else}
      <TableCard>
        <Table.Root>
          <Table.Header>
            <Table.Row>
              <Table.Head>{i18n.t.transactions.reference}</Table.Head>
              <Table.Head>{i18n.t.common.id}</Table.Head>
              <Table.Head>{i18n.t.transactions.expiresAt}</Table.Head>
              <Table.Head class="text-right"><span class="sr-only">{i18n.t.dashboard.remaining}</span></Table.Head>
            </Table.Row>
          </Table.Header>
          <Table.Body>
            {#each expiring.soonest as transaction (transaction.id)}
              <Table.Row>
                <Table.Cell>
                  <a
                    class="text-primary font-medium hover:underline"
                    href={resolve('/transactions/[id]', { id: transaction.id ?? '' })}
                  >
                    {transaction.reference || i18n.t.transactions.noReference}
                  </a>
                </Table.Cell>
                <Table.Cell><ResourceId id={transaction.id} /></Table.Cell>
                <Table.Cell class="text-muted-foreground">{formatDateTime(transaction.expiresAt, i18n.locale)}</Table.Cell>
                <Table.Cell class="text-warning text-right font-medium">
                  {transaction.expiresAt ? formatRemaining(transaction.expiresAt, updatedAt ?? new Date(), i18n.locale) : ''}
                </Table.Cell>
              </Table.Row>
            {/each}
          </Table.Body>
        </Table.Root>
      </TableCard>
      {#if expiring.hasMore}
        <p class="text-muted-foreground mt-2 text-xs">{i18n.t.dashboard.soonestPartial(expiring.found)}</p>
      {/if}
    {/if}
  </Card.Content>
</Card.Root>

{#if bucketNames}
  <BucketVolumes names={bucketNames} version={volumesVersion} />
{/if}
