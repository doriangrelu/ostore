<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import ArrowLeftRightIcon from '@lucide/svelte/icons/arrow-left-right';
  import BoxesIcon from '@lucide/svelte/icons/boxes';
  import LayoutDashboardIcon from '@lucide/svelte/icons/layout-dashboard';
  import ServerIcon from '@lucide/svelte/icons/server';
  import * as Sidebar from '$lib/components/ui/sidebar/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { identity } from '$lib/identity.svelte';

  const dashboard = resolve('/');
  const buckets = resolve('/buckets');
  const transactions = resolve('/transactions');
  const drivers = resolve('/drivers');
  const onDrivers = $derived(page.route.id?.startsWith('/drivers') === true);

  // Un objet est rangé sous les buckets, sauf s'il est ouvert depuis une transaction.
  const fromTransaction = $derived(page.url.searchParams.has('transaction'));
  const onTransactions = $derived(
    page.route.id?.startsWith('/transactions') === true ||
      (page.route.id?.startsWith('/objects') === true && fromTransaction),
  );
  const onBuckets = $derived(
    page.route.id?.startsWith('/buckets') === true ||
      (page.route.id?.startsWith('/objects') === true && !fromTransaction),
  );
</script>

<Sidebar.Root collapsible="icon">
  <Sidebar.Header>
    <a href={dashboard} class="flex items-center gap-2.5 rounded-lg p-1.5">
      <div
        class="flex size-8 shrink-0 items-center justify-center rounded-lg bg-gradient-to-br from-indigo-500 to-violet-600 text-white shadow-sm"
      >
        <BoxesIcon class="size-4" />
      </div>
      <div class="flex min-w-0 flex-col leading-tight group-data-[collapsible=icon]:hidden">
        <span class="font-semibold">{i18n.t.app.title}</span>
        <span class="text-muted-foreground truncate text-xs">{i18n.t.app.subtitle}</span>
      </div>
    </a>
  </Sidebar.Header>
  <Sidebar.Content>
    <Sidebar.Group>
      <Sidebar.Menu>
        <Sidebar.MenuItem>
          <Sidebar.MenuButton isActive={page.route.id === '/'} tooltipContent={i18n.t.nav.dashboard}>
            {#snippet child({ props })}
              <a href={dashboard} aria-current={page.route.id === '/' ? 'page' : undefined} {...props}><LayoutDashboardIcon /><span>{i18n.t.nav.dashboard}</span></a>
            {/snippet}
          </Sidebar.MenuButton>
        </Sidebar.MenuItem>
        <Sidebar.MenuItem>
          <Sidebar.MenuButton isActive={onBuckets} tooltipContent={i18n.t.nav.buckets}>
            {#snippet child({ props })}
              <a href={buckets} aria-current={onBuckets ? 'page' : undefined} {...props}><DatabaseIcon /><span>{i18n.t.nav.buckets}</span></a>
            {/snippet}
          </Sidebar.MenuButton>
        </Sidebar.MenuItem>
        <Sidebar.MenuItem>
          <Sidebar.MenuButton isActive={onTransactions} tooltipContent={i18n.t.nav.transactions}>
            {#snippet child({ props })}
              <a href={transactions} aria-current={onTransactions ? 'page' : undefined} {...props}>
                <ArrowLeftRightIcon /><span>{i18n.t.nav.transactions}</span>
              </a>
            {/snippet}
          </Sidebar.MenuButton>
        </Sidebar.MenuItem>
        {#if identity.can('ADMIN')}
          <Sidebar.MenuItem>
            <Sidebar.MenuButton isActive={onDrivers} tooltipContent={i18n.t.nav.drivers}>
              {#snippet child({ props })}
                <a href={drivers} aria-current={onDrivers ? 'page' : undefined} {...props}>
                  <ServerIcon /><span>{i18n.t.nav.drivers}</span>
                </a>
              {/snippet}
            </Sidebar.MenuButton>
          </Sidebar.MenuItem>
        {/if}
      </Sidebar.Menu>
    </Sidebar.Group>
  </Sidebar.Content>
  <Sidebar.Rail />
</Sidebar.Root>
