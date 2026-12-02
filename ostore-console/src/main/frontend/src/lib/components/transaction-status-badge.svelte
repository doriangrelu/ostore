<script lang="ts">
  import { Badge, type BadgeVariant } from '$lib/components/ui/badge/index.js';
  import { transactionStatusLabel } from '$lib/i18n/i18n.svelte';

  let { status }: { status: string | undefined } = $props();

  /** Une transaction ouverte attend une action : elle ressort ; une transaction close est en retrait. */
  const VARIANTS: Record<string, BadgeVariant> = {
    OPEN: 'default',
    COMMITTED: 'secondary',
    ROLLED_BACK: 'outline',
    EXPIRED: 'destructive',
  };
</script>

<Badge variant={VARIANTS[status ?? ''] ?? 'outline'}>{transactionStatusLabel(status)}</Badge>
