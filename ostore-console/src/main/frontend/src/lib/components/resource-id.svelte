<script lang="ts">
  import CheckIcon from '@lucide/svelte/icons/check';
  import CopyIcon from '@lucide/svelte/icons/copy';
  import { toast } from 'svelte-sonner';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { shortId } from '$lib/format';

  /** Identifiant d'une ressource : forme courte, identifiant complet au survol, copie du complet. */
  let { id }: { id: string | undefined } = $props();

  let copied = $state(false);

  async function copy(): Promise<void> {
    if (!id) {
      return;
    }
    try {
      await navigator.clipboard.writeText(id);
      copied = true;
      toast.success(i18n.t.common.idCopied);
      setTimeout(() => (copied = false), 1500);
    } catch (error) {
      // Presse-papiers refusé (contexte non sécurisé, permission) : l'identifiant reste lisible au survol.
      console.warn('Clipboard unavailable', error);
      toast.error(i18n.t.common.copyFailed);
    }
  }
</script>

<span class="inline-flex items-center gap-1">
  <code class="text-muted-foreground font-mono text-xs" title={id}>{shortId(id)}</code>
  {#if id}
    <button
      type="button"
      class="text-muted-foreground hover:text-primary hover:bg-primary/10 rounded p-0.5 transition-colors"
      aria-label={i18n.t.common.copyId}
      title={i18n.t.common.copyId}
      onclick={copy}
    >
      {#if copied}<CheckIcon class="size-3.5" />{:else}<CopyIcon class="size-3.5" />{/if}
    </button>
  {/if}
</span>
