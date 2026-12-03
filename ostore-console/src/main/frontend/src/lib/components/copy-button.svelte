<script lang="ts">
  import CheckIcon from '@lucide/svelte/icons/check';
  import CopyIcon from '@lucide/svelte/icons/copy';
  import { toast } from 'svelte-sonner';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Bouton qui copie un texte dans le presse-papiers, avec un retour visuel et un message. */
  let { text, label, copiedMessage }: { text: string; label: string; copiedMessage: string } = $props();

  let copied = $state(false);

  async function copy(): Promise<void> {
    try {
      await navigator.clipboard.writeText(text);
      copied = true;
      toast.success(copiedMessage);
      setTimeout(() => (copied = false), 1500);
    } catch (error) {
      // Presse-papiers refusé (contexte non sécurisé, permission) : le texte reste lisible à l'écran.
      console.warn('Clipboard unavailable', error);
      toast.error(i18n.t.common.copyFailed);
    }
  }
</script>

<button
  type="button"
  class="text-muted-foreground hover:text-primary hover:bg-primary/10 shrink-0 rounded p-0.5 transition-colors"
  aria-label={label}
  title={label}
  onclick={copy}
>
  {#if copied}<CheckIcon class="size-3.5" />{:else}<CopyIcon class="size-3.5" />{/if}
</button>
