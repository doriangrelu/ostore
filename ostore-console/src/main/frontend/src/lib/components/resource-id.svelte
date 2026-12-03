<script lang="ts">
  import CopyButton from '$lib/components/copy-button.svelte';
  import { shortId } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Identifiant d'une ressource : forme courte, identifiant complet au survol, copie du complet. */
  let { id }: { id: string | undefined } = $props();
</script>

<span class="inline-flex items-center gap-1">
  <code class="text-muted-foreground font-mono text-xs" title={id}>{shortId(id)}</code>
  {#if id}
    <CopyButton text={id} label={i18n.t.common.copyId} copiedMessage={i18n.t.common.idCopied} />
  {/if}
</span>
