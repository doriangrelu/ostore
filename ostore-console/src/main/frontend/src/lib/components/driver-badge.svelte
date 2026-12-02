<script lang="ts">
  import CloudIcon from '@lucide/svelte/icons/cloud';
  import HardDriveIcon from '@lucide/svelte/icons/hard-drive';
  import ServerIcon from '@lucide/svelte/icons/server';
  import type { Component } from 'svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';

  /** Driver d'un bucket : son instance, son type en info-bulle et une icône selon ce type. */
  let { driver, type }: { driver: string | undefined; type: string | undefined } = $props();

  const ICONS: Record<string, Component> = { filesystem: HardDriveIcon, s3: CloudIcon };
  const Icon = $derived(ICONS[type ?? ''] ?? ServerIcon);
</script>

<Badge variant="info" title={type}>
  <Icon />
  {driver ?? '—'}
</Badge>
