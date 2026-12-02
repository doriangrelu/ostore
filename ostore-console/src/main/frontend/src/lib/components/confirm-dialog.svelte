<script lang="ts">
  import * as AlertDialog from '$lib/components/ui/alert-dialog/index.js';
  import { buttonVariants } from '$lib/components/ui/button/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Confirmation d'une action irréversible (ADR-0017 §4) : rien ne part avant l'accord explicite. */
  let {
    open = $bindable(false),
    title,
    description,
    confirmLabel,
    destructive = true,
    onconfirm,
  }: {
    open?: boolean;
    title: string;
    description: string;
    confirmLabel: string;
    /** Faux pour une action définitive mais attendue (commit) : bouton principal plutôt que rouge. */
    destructive?: boolean;
    onconfirm: () => unknown;
  } = $props();

  let busy = $state(false);

  async function confirm(): Promise<void> {
    busy = true;
    try {
      await onconfirm();
    } finally {
      busy = false;
      open = false;
    }
  }
</script>

<AlertDialog.Root bind:open>
  <AlertDialog.Content>
    <AlertDialog.Header>
      <AlertDialog.Title>{title}</AlertDialog.Title>
      <AlertDialog.Description>{description}</AlertDialog.Description>
    </AlertDialog.Header>
    <AlertDialog.Footer>
      <AlertDialog.Cancel disabled={busy}>{i18n.t.common.cancel}</AlertDialog.Cancel>
      <AlertDialog.Action class={buttonVariants({ variant: destructive ? 'destructive' : 'default' })} disabled={busy} onclick={confirm}>
        {confirmLabel}
      </AlertDialog.Action>
    </AlertDialog.Footer>
  </AlertDialog.Content>
</AlertDialog.Root>
