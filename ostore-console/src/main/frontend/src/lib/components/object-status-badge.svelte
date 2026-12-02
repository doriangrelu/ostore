<script lang="ts">
  import { Badge, type BadgeVariant } from '$lib/components/ui/badge/index.js';
  import { statusLabel } from '$lib/i18n/i18n.svelte';

  let { status }: { status: string | undefined } = $props();

  /** Actif : vert ; en attente de sa transaction : ambre. */
  const VARIANTS: Record<string, BadgeVariant> = { ACTIVE: 'success', PENDING: 'warning' };
</script>

<Badge variant={VARIANTS[status ?? ''] ?? 'muted'}>{statusLabel(status)}</Badge>
