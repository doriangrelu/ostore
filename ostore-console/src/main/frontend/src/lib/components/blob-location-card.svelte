<script lang="ts">
  import TriangleAlertIcon from '@lucide/svelte/icons/triangle-alert';
  import { untrack } from 'svelte';
  import { type ObjectStorage, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import CopyButton from '$lib/components/copy-button.svelte';
  import DriverBadge from '$lib/components/driver-badge.svelte';
  import { Badge } from '$lib/components/ui/badge/index.js';
  import * as Card from '$lib/components/ui/card/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /**
   * Emplacement du blob d'un objet, pour le diagnostic : driver, chemin enregistré, adresse sur le support et
   * révision (ADR-0019 §1). Rechargé quand la version de l'objet change (remplacement, déplacement).
   */
  let {
    id,
    transactionId,
    version,
  }: { id: string; transactionId: string | undefined; version: string | undefined } = $props();

  let location = $state<ObjectStorage | undefined>();
  const outdated = $derived(location !== undefined && (location.revision ?? 0) < (location.bucketRevision ?? 0));

  async function load(): Promise<void> {
    const requested = `${id}|${transactionId}|${version}`;
    const header = { 'X-OStore-Transaction-Id': transactionId };
    const result = await attempt(() =>
      api.GET('/api/v1/objects/{id}/storage', { params: { path: { id }, header } }),
    );
    if (requested !== `${id}|${transactionId}|${version}`) {
      // Réponse d'une version quittée entre-temps : ignorée.
      return;
    }
    if (result?.data) {
      location = result.data;
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  $effect(() => {
    void id;
    void transactionId;
    void version;
    untrack(() => load());
  });
</script>

<Card.Root class="shadow-sm">
  <Card.Header>
    <Card.Title>{i18n.t.objects.storageTitle}</Card.Title>
    <Card.Description>{i18n.t.objects.storageIntro}</Card.Description>
  </Card.Header>
  <Card.Content>
    {#if !location}
      <p class="text-muted-foreground">{i18n.t.common.loading}</p>
    {:else}
      <dl class="grid gap-x-6 gap-y-2 sm:grid-cols-[max-content_1fr]">
        <dt class="text-muted-foreground">{i18n.t.objects.storageDriver}</dt>
        <dd><DriverBadge driver={location.driver} type={location.driverType} /></dd>
        <dt class="text-muted-foreground">{i18n.t.objects.storagePath}</dt>
        <dd class="flex items-start gap-1">
          <code class="font-mono text-sm break-all">{location.path}</code>
          <CopyButton
            text={location.path ?? ''}
            label={i18n.t.objects.copyPath}
            copiedMessage={i18n.t.objects.pathCopied}
          />
        </dd>
        <dt class="text-muted-foreground">{i18n.t.objects.storageAddress}</dt>
        <dd class="flex items-start gap-1">
          {#if location.address}
            <code class="font-mono text-sm break-all">{location.address}</code>
            <CopyButton
              text={location.address}
              label={i18n.t.objects.copyAddress}
              copiedMessage={i18n.t.objects.addressCopied}
            />
          {:else}
            <span class="text-muted-foreground">{i18n.t.objects.addressUnknown}</span>
          {/if}
        </dd>
        <dt class="text-muted-foreground">{i18n.t.objects.storageRevision}</dt>
        <dd class="flex flex-wrap items-center gap-2">
          {location.revision}
          {#if outdated}
            <Badge variant="warning" title={i18n.t.objects.outdatedHint}>
              <TriangleAlertIcon />{i18n.t.objects.outdated(location.bucketRevision ?? 0)}
            </Badge>
          {/if}
        </dd>
      </dl>
    {/if}
  </Card.Content>
</Card.Root>
