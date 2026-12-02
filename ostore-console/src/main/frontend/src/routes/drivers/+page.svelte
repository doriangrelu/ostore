<script lang="ts">
  import { resolve } from '$app/paths';
  import ServerIcon from '@lucide/svelte/icons/server';
  import { onMount } from 'svelte';
  import { type Driver, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import DriverBadge from '$lib/components/driver-badge.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  let drivers = $state<Driver[] | undefined>();

  onMount(async () => {
    const result = await attempt(() => api.GET('/api/v1/drivers'));
    if (result?.data) {
      drivers = result.data.drivers ?? [];
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  });
</script>

<PageHeader icon={ServerIcon} title={i18n.t.drivers.title} description={i18n.t.drivers.subtitle} />

{#if drivers === undefined}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else if drivers.length === 0}
  <EmptyState icon={ServerIcon} text={i18n.t.drivers.empty} />
{:else}
  <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
    {#each drivers as driver (driver.id)}
      <a href={resolve('/drivers/[id]', { id: driver.id ?? '' })} class="group rounded-xl focus-visible:outline-none">
        <Card.Root class="group-hover:border-primary/40 group-focus-visible:ring-ring/50 h-full shadow-sm transition-colors group-focus-visible:ring-3">
          <Card.Header class="flex flex-row flex-wrap items-center gap-2">
            <DriverBadge driver={driver.id} type={driver.type} link={false} />
            <span class="text-muted-foreground text-xs">{driver.type}</span>
            {#if driver.isDefault}
              <Badge variant="success" class="ml-auto">{i18n.t.drivers.default}</Badge>
            {/if}
          </Card.Header>
          <Card.Content class="grid gap-3 text-sm">
            <p class="text-muted-foreground">{driver.description}</p>
            <dl class="grid grid-cols-2 gap-2">
              <div>
                <dt class="text-muted-foreground text-xs">{i18n.t.drivers.layout}</dt>
                <dd class="font-mono">{driver.defaultLayout}</dd>
              </div>
              <div>
                <dt class="text-muted-foreground text-xs">{i18n.t.drivers.bucketCount}</dt>
                <dd class="font-semibold tabular-nums">{driver.bucketCount}</dd>
              </div>
            </dl>
          </Card.Content>
        </Card.Root>
      </a>
    {/each}
  </div>
{/if}
