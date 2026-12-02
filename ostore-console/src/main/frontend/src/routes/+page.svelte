<script lang="ts">
  import LayoutDashboardIcon from '@lucide/svelte/icons/layout-dashboard';
  import PageHeader from '$lib/components/page-header.svelte';
  import { i18n } from '$lib/i18n/i18n.svelte';
</script>

<!-- Tableau de bord : indicateurs ajoutés en T4.7. -->
<PageHeader icon={LayoutDashboardIcon} title={i18n.t.dashboard.title} description={i18n.t.dashboard.intro} />
