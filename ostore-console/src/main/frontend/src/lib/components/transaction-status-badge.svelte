<script lang="ts">
  import { Badge, type BadgeVariant } from '$lib/components/ui/badge/index.js';
  import { transactionStatusLabel } from '$lib/i18n/i18n.svelte';

  let { status }: { status: string | undefined } = $props();

  /** Ouverte : accent (une action est attendue) ; validée : vert ; abandonnée : en retrait ; expirée : rouge. */
  const VARIANTS: Record<string, BadgeVariant> = {
    OPEN: 'info',
    COMMITTED: 'success',
    ROLLED_BACK: 'muted',
    EXPIRED: 'destructive',
  };
</script>

<Badge variant={VARIANTS[status ?? ''] ?? 'outline'}>{transactionStatusLabel(status)}</Badge>
