<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import ServerIcon from '@lucide/svelte/icons/server';
  import { untrack } from 'svelte';
  import { type Bucket, type Driver, type Layout, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import EmptyState from '$lib/components/empty-state.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  const id = $derived(page.params.id ?? '');

  let driver = $state<Driver | undefined>();
  let layout = $state<Layout | undefined>();
  let buckets = $state<Bucket[] | undefined>();
  let notFound = $state(false);

  const properties = $derived(Object.entries(driver?.publicProperties ?? {}));

  /** Le driver, la description de sa stratégie et ses buckets (la liste des buckets porte leur driver). */
  async function load(): Promise<void> {
    const requested = id;
    const [found, layouts, all] = await Promise.all([
      attempt(() => api.GET('/api/v1/drivers/{id}', { params: { path: { id: requested } } })),
      attempt(() => api.GET('/api/v1/layouts')),
      attempt(() => api.GET('/api/v1/buckets')),
    ]);
    if (requested !== id) {
      return;
    }

    for (const result of [found, layouts, all]) {
      if (result?.error) {
        notifyProblem(result.error, result.response);
      }
    }
    driver = found?.data;
    notFound = found?.response.status === 404;
    layout = layouts?.data?.layouts?.find((candidate) => candidate.name === driver?.defaultLayout);
    buckets = (all?.data?.buckets ?? []).filter((bucket) => bucket.driver === requested);
  }

  $effect(() => {
    if (!id) {
      return;
    }
    untrack(() => {
      driver = undefined;
      layout = undefined;
      buckets = undefined;
      notFound = false;
      load();
    });
  });
</script>

<PageHeader icon={ServerIcon} title={id} description={driver?.type ?? i18n.t.drivers.title}>
  {#snippet back()}
    <Button variant="ghost" size="icon" href={resolve('/drivers')} aria-label={i18n.t.common.back}>
      <ArrowLeftIcon />
    </Button>
  {/snippet}
  {#snippet badge()}
    {#if driver?.isDefault}<Badge variant="success">{i18n.t.drivers.default}</Badge>{/if}
  {/snippet}
</PageHeader>

{#if notFound}
  <EmptyState icon={ServerIcon} text={i18n.t.drivers.notFound(id)} />
{:else if !driver}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else}
  <div class="grid gap-4 lg:grid-cols-2">
    <Card.Root class="shadow-sm">
      <Card.Header>
        <Card.Title>{i18n.t.drivers.details}</Card.Title>
        <Card.Description>{driver.description}</Card.Description>
      </Card.Header>
      <Card.Content>
        <dl class="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-[max-content_1fr]">
          <dt class="text-muted-foreground">{i18n.t.drivers.type}</dt>
          <dd class="font-mono">{driver.type}</dd>
          <dt class="text-muted-foreground">{i18n.t.drivers.layout}</dt>
          <dd>
            <span class="font-mono">{driver.defaultLayout}</span>
            {#if layout?.description}
              <p class="text-muted-foreground text-xs">{layout.description}</p>
            {/if}
          </dd>
          <dt class="text-muted-foreground">{i18n.t.drivers.bucketCount}</dt>
          <dd class="tabular-nums">{driver.bucketCount}</dd>
        </dl>
      </Card.Content>
    </Card.Root>

    <Card.Root class="shadow-sm">
      <Card.Header>
        <Card.Title>{i18n.t.drivers.properties}</Card.Title>
        <Card.Description>{i18n.t.drivers.secretsNote}</Card.Description>
      </Card.Header>
      <Card.Content>
        {#if properties.length === 0}
          <p class="text-muted-foreground text-sm">{i18n.t.drivers.noProperties}</p>
        {:else}
          <dl class="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-[max-content_1fr]">
            {#each properties as [name, value] (name)}
              <dt class="text-primary font-mono">{name}</dt>
              <dd class="font-mono break-all">{value}</dd>
            {/each}
          </dl>
        {/if}
      </Card.Content>
    </Card.Root>
  </div>

  <h2 class="text-lg font-semibold">{i18n.t.drivers.buckets}</h2>
  {#if buckets === undefined}
    <p class="text-muted-foreground">{i18n.t.common.loading}</p>
  {:else if buckets.length === 0}
    <EmptyState icon={DatabaseIcon} text={i18n.t.drivers.noBuckets} />
  {:else}
    <TableCard>
      <Table.Root>
        <Table.Header>
          <Table.Row>
            <Table.Head>{i18n.t.common.name}</Table.Head>
            <Table.Head>{i18n.t.common.id}</Table.Head>
            <Table.Head>{i18n.t.common.createdAt}</Table.Head>
          </Table.Row>
        </Table.Header>
        <Table.Body>
          {#each buckets as bucket (bucket.id)}
            <Table.Row>
              <Table.Cell>
                <a
                  class="text-primary font-medium hover:underline"
                  href={resolve('/buckets/[name]', { name: bucket.name ?? '' })}
                >
                  {bucket.name}
                </a>
              </Table.Cell>
              <Table.Cell><ResourceId id={bucket.id} /></Table.Cell>
              <Table.Cell class="text-muted-foreground">{formatDateTime(bucket.createdAt, i18n.locale)}</Table.Cell>
            </Table.Row>
          {/each}
        </Table.Body>
      </Table.Root>
    </TableCard>
  {/if}
{/if}
