<script lang="ts">
  import { resolve } from '$app/paths';
  import { page } from '$app/state';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import LayoutDashboardIcon from '@lucide/svelte/icons/layout-dashboard';
  import * as Sidebar from '$lib/components/ui/sidebar/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  const dashboard = resolve('/');
  const buckets = resolve('/buckets');

  // Un objet est rangé sous les buckets : son écran garde « Buckets » actif.
  const onBuckets = $derived(
    page.route.id?.startsWith('/buckets') === true || page.route.id?.startsWith('/objects') === true,
  );
</script>

<Sidebar.Root collapsible="icon">
  <Sidebar.Header>
    <div class="flex flex-col px-2 py-1 group-data-[collapsible=icon]:hidden">
      <span class="font-semibold">{i18n.t.app.title}</span>
      <span class="text-muted-foreground text-xs">{i18n.t.app.subtitle}</span>
    </div>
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
      </Sidebar.Menu>
    </Sidebar.Group>
  </Sidebar.Content>
  <Sidebar.Rail />
</Sidebar.Root>
