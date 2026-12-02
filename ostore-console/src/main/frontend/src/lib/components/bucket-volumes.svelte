<script lang="ts">
  import { resolve } from '$app/paths';
  import HardDriveIcon from '@lucide/svelte/icons/hard-drive';
  import { untrack } from 'svelte';
  import { type Bucket, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import EmptyState from '$lib/components/empty-state.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import * as Card from '$lib/components/ui/card/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import DriverBadge from '$lib/components/driver-badge.svelte';
  import { mapWithLimit, usageByDriver } from '$lib/dashboard';
  import { formatSize } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /**
   * Nombre d'objets et volume de chaque bucket. Ces comptages sont calculés à la demande par le détail d'un bucket
   * (ADR-0017 §5) : un appel par bucket, quatre à la fois, sur les MAX_BUCKETS premiers buckets par nom.
   * Rechargé quand version change (bouton Actualiser), pas par l'actualisation automatique.
   */
  let { names, version }: { names: string[]; version: number } = $props();

  const MAX_BUCKETS = 50;
  const CONCURRENCY = 4;

  let details = $state<Bucket[] | undefined>();
  let allFailed = $state(false);
  let generation = 0;

  const byDriver = $derived(usageByDriver(details ?? []));

  const total = $derived((details ?? []).reduce((sum, bucket) => sum + (bucket.totalSize ?? 0), 0));

  async function load(): Promise<void> {
    const request = ++generation;
    const shown = names.slice(0, MAX_BUCKETS);

    const results = await mapWithLimit(shown, CONCURRENCY, (name) =>
      attempt(() => api.GET('/api/v1/buckets/{name}', { params: { path: { name } } })),
    );
    if (request !== generation) {
      return;
    }

    // Un bucket supprimé entre la liste et son détail répond 404 : il est simplement omis.
    const failed = results.find((result) => result?.error && result.response.status !== 404);
    if (failed) {
      notifyProblem(failed.error, failed.response);
    }
    const found = results.flatMap((result) => (result?.data ? [result.data] : []));
    // Rien de lu alors qu'il y a des buckets (serveur injoignable) : un échec, pas une liste vide.
    allFailed = found.length === 0 && shown.length > 0;
    details = found.sort((a, b) => (b.totalSize ?? 0) - (a.totalSize ?? 0));
  }

  /** Part du volume total, entre 0 et 1. */
  function share(bucket: Bucket): number {
    return total === 0 ? 0 : (bucket.totalSize ?? 0) / total;
  }

  const percent = $derived(new Intl.NumberFormat(i18n.locale, { style: 'percent', maximumFractionDigits: 0 }));

  // Chargé à l'affichage, puis à chaque changement de version ; la liste des noms, réaffectée à chaque actualisation
  // automatique des indicateurs, ne relance rien (untrack).
  $effect(() => {
    void version;
    untrack(load);
  });
</script>

<Card.Root class="shadow-sm">
  <Card.Header>
    <Card.Title>{i18n.t.dashboard.volumesTitle}</Card.Title>
    {#if names.length > MAX_BUCKETS}
      <Card.Description>{i18n.t.dashboard.volumesLimited(MAX_BUCKETS, names.length)}</Card.Description>
    {/if}
  </Card.Header>
  <Card.Content>
    {#if details === undefined}
      <p class="text-muted-foreground text-sm">{i18n.t.common.loading}</p>
    {:else if allFailed}
      <p class="text-destructive text-sm">{i18n.t.dashboard.volumesFailed}</p>
    {:else if details.length === 0}
      <EmptyState icon={HardDriveIcon} text={i18n.t.buckets.empty} />
    {:else}
      <TableCard>
        <Table.Root>
          <Table.Header>
            <Table.Row>
              <Table.Head>{i18n.t.common.name}</Table.Head>
              <Table.Head>{i18n.t.buckets.driver}</Table.Head>
              <Table.Head class="text-right">{i18n.t.buckets.objectCount}</Table.Head>
              <Table.Head class="text-right">{i18n.t.buckets.totalSize}</Table.Head>
              <Table.Head class="w-1/3">{i18n.t.dashboard.share}</Table.Head>
            </Table.Row>
          </Table.Header>
          <Table.Body>
            {#each details as bucket (bucket.name)}
              <Table.Row>
                <Table.Cell>
                  <a
                    class="text-primary font-medium hover:underline"
                    href={resolve('/buckets/[name]', { name: bucket.name ?? '' })}
                  >
                    {bucket.name}
                  </a>
                </Table.Cell>
                <Table.Cell><DriverBadge driver={bucket.driver} type={bucket.driverType} /></Table.Cell>
                <Table.Cell class="text-right tabular-nums">{bucket.objectCount ?? 0}</Table.Cell>
                <Table.Cell class="text-right tabular-nums">{formatSize(bucket.totalSize ?? 0, i18n.locale)}</Table.Cell>
                <Table.Cell>
                  <div class="flex items-center gap-2">
                    <div class="bg-muted h-2 flex-1 overflow-hidden rounded-full">
                      <div class="bg-primary h-full rounded-full" style:width="{share(bucket) * 100}%"></div>
                    </div>
                    <span class="text-muted-foreground w-12 text-right text-xs tabular-nums">
                      {percent.format(share(bucket))}
                    </span>
                  </div>
                </Table.Cell>
              </Table.Row>
            {/each}
          </Table.Body>
        </Table.Root>
      </TableCard>
    {/if}
  </Card.Content>
</Card.Root>

{#if details && !allFailed && byDriver.length > 0}
  <Card.Root class="shadow-sm">
    <Card.Header>
      <Card.Title>{i18n.t.dashboard.byDriverTitle}</Card.Title>
      {#if names.length > MAX_BUCKETS}
        <Card.Description>{i18n.t.dashboard.volumesLimited(MAX_BUCKETS, names.length)}</Card.Description>
      {/if}
    </Card.Header>
    <Card.Content class="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
      {#each byDriver as usage (usage.driver)}
        <div class="bg-muted/40 grid gap-2 rounded-lg border p-3">
          <div class="flex items-center justify-between gap-2">
            <DriverBadge driver={usage.driver} type={usage.driverType} />
            <span class="text-muted-foreground text-xs">{usage.driverType}</span>
          </div>
          <dl class="grid grid-cols-3 gap-2 text-sm">
            <div>
              <dt class="text-muted-foreground text-xs">{i18n.t.dashboard.buckets}</dt>
              <dd class="font-semibold tabular-nums">{usage.buckets}</dd>
            </div>
            <div>
              <dt class="text-muted-foreground text-xs">{i18n.t.buckets.objectCount}</dt>
              <dd class="font-semibold tabular-nums">{usage.objects}</dd>
            </div>
            <div>
              <dt class="text-muted-foreground text-xs">{i18n.t.buckets.totalSize}</dt>
              <dd class="font-semibold tabular-nums">{formatSize(usage.size, i18n.locale)}</dd>
            </div>
          </dl>
          <div class="bg-muted h-1.5 overflow-hidden rounded-full">
            <div class="bg-primary h-full rounded-full" style:width="{total === 0 ? 0 : (usage.size / total) * 100}%"></div>
          </div>
        </div>
      {/each}
    </Card.Content>
  </Card.Root>
{/if}
