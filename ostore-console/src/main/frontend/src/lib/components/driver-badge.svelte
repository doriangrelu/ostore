<script lang="ts">
  import { resolve } from '$app/paths';
  import CloudIcon from '@lucide/svelte/icons/cloud';
  import HardDriveIcon from '@lucide/svelte/icons/hard-drive';
  import ServerIcon from '@lucide/svelte/icons/server';
  import type { Component } from 'svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';

  /**
   * Driver d'un bucket : son instance, son type en info-bulle et une icône selon ce type. Lien vers la page du
   * driver, sauf si link est faux (badge déjà dans un lien).
   */
  let {
    driver,
    type,
    link = true,
  }: { driver: string | undefined; type: string | undefined; link?: boolean } = $props();

  const href = $derived(link && driver ? resolve('/drivers/[id]', { id: driver }) : undefined);

  const ICONS: Record<string, Component> = { filesystem: HardDriveIcon, s3: CloudIcon };
  const Icon = $derived(ICONS[type ?? ''] ?? ServerIcon);
</script>

<Badge variant="info" title={type} {href}>
  <Icon />
  {driver ?? '—'}
</Badge>
