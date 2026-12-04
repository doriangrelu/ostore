<script lang="ts">
  import { untrack } from 'svelte';
  import { toast } from 'svelte-sonner';
  import type { ContentUpload, UploadControl } from '$lib/api/objects';
  import { partsApi } from '$lib/api/uploads';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import { Textarea } from '$lib/components/ui/textarea/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { type Metadata, formatMetadata, parseMetadata } from '$lib/metadata';
  import { ResumableUploadError, UploadCancelledError } from '$lib/upload/multipart';

  /**
   * Choix d'un fichier, de son nom (prérempli avec celui du fichier, modifiable) et de ses métadonnées, pour un dépôt
   * ou un remplacement. onsubmit renvoie true quand l'envoi a réussi : la fenêtre se ferme alors. Un gros fichier part en
   * parties : barre de progression, Annuler (abandonne l'envoi, désactivé pendant la finalisation, qui ne s'annule
   * plus) et, après une interruption, Reprendre (renvoie les seules parties manquantes ; le fichier ne change plus).
   */
  let {
    open = $bindable(false),
    title,
    submitLabel,
    initialName = '',
    initialMetadata = {},
    onsubmit,
  }: {
    open?: boolean;
    title: string;
    submitLabel: string;
    initialName?: string;
    initialMetadata?: Metadata;
    onsubmit: (upload: ContentUpload, control: UploadControl) => Promise<boolean>;
  } = $props();

  let files = $state<FileList | undefined>();
  let name = $state('');
  let metadataText = $state('');
  let busy = $state(false);
  /** Progression de l'envoi en parties, de 0 à 1 ; absente pour un envoi en un seul flux. */
  let progress = $state<number | undefined>();
  /** Envoi en parties interrompu, repris par « Reprendre » ou abandonné à la fermeture. */
  let resumeId = $state<string | undefined>();
  /** Finalisation en cours : le serveur assemble les parties, l'envoi ne peut plus être annulé. */
  let completing = $state(false);
  let controller: AbortController | undefined;

  const parsed = $derived(parseMetadata(metadataText));
  const file = $derived(files?.[0]);
  /** Fichier, nom et métadonnées sont figés pendant l'envoi et tant qu'il reste à reprendre. */
  const locked = $derived(busy || resumeId !== undefined);

  // Valeurs de départ à chaque ouverture, et seulement alors.
  $effect(() => {
    if (open) {
      untrack(() => {
        files = undefined;
        name = initialName;
        metadataText = formatMetadata(initialMetadata);
      });
    }
  });

  function onFileChosen(): void {
    if (file && name.trim() === '') {
      name = file.name;
    }
  }

  // À la fermeture : un envoi en cours est annulé, un envoi interrompu est abandonné côté serveur.
  $effect(() => {
    if (!open) {
      untrack(discard);
    }
  });

  function discard(): void {
    controller?.abort();
    if (resumeId !== undefined) {
      partsApi.abort(resumeId).catch((error) => console.warn('OStore upload abort failed', error));
      resumeId = undefined;
    }
    progress = undefined;
  }

  /** Annuler : interrompt l'envoi en cours (qui est alors abandonné), ou ferme la fenêtre. */
  function cancel(): void {
    if (busy && controller) {
      controller.abort();
    } else {
      open = false;
    }
  }

  async function submit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (!file || !parsed.ok) {
      return;
    }

    controller = new AbortController();
    const control: UploadControl = {
      signal: controller.signal,
      resumeId,
      onProgress: (sent, total) => (progress = total > 0 ? sent / total : 0),
      onCompleting: () => (completing = true),
    };
    busy = true;
    try {
      open = !(await onsubmit({ file, name, metadata: parsed.metadata }, control));
      resumeId = undefined;
    } catch (error) {
      interrupted(error);
    } finally {
      busy = false;
      completing = false;
      controller = undefined;
    }
  }

  function interrupted(error: unknown): void {
    if (error instanceof UploadCancelledError) {
      toast.info(i18n.t.objects.uploadCancelled);
      resumeId = undefined;
      open = false;
    } else if (error instanceof ResumableUploadError) {
      resumeId = error.uploadId;
      toast.error(i18n.t.errors.title, { description: i18n.t.objects.uploadInterrupted });
    } else {
      throw error;
    }
  }
</script>

<Dialog.Root bind:open>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{title}</Dialog.Title>
    </Dialog.Header>
    <form class="grid gap-4" onsubmit={submit}>
      <div class="grid gap-2">
        <Label for="content-file">{i18n.t.objects.file}</Label>
        <Input id="content-file" type="file" required disabled={locked} bind:files onchange={onFileChosen} />
      </div>
      <div class="grid gap-2">
        <Label for="content-name">{i18n.t.common.name}</Label>
        <Input id="content-name" disabled={locked} bind:value={name} />
      </div>
      <div class="grid gap-2">
        <Label for="content-metadata">{i18n.t.objects.metadata}</Label>
        <Textarea
          id="content-metadata"
          rows={4}
          class="font-mono"
          placeholder="author=alice"
          aria-invalid={!parsed.ok}
          aria-describedby="content-metadata-hint"
          disabled={locked}
          bind:value={metadataText}
        />
        <p id="content-metadata-hint" class={parsed.ok ? 'text-muted-foreground text-sm' : 'text-destructive text-sm'}>
          {parsed.ok ? i18n.t.objects.metadataHint : i18n.t.objects.metadataInvalid(parsed.line)}
        </p>
      </div>
      {#if progress !== undefined}
        <div class="grid gap-2">
          <div
            class="bg-muted h-2 overflow-hidden rounded-full"
            role="progressbar"
            aria-label={i18n.t.objects.uploadProgress(Math.floor(progress * 100))}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={Math.floor(progress * 100)}
          >
            <div class="bg-primary h-full transition-[width]" style:width="{progress * 100}%"></div>
          </div>
          <p class="text-muted-foreground text-sm">{i18n.t.objects.uploadProgress(Math.floor(progress * 100))}</p>
        </div>
      {/if}
      {#if resumeId !== undefined && !busy}
        <p class="text-destructive text-sm">{i18n.t.objects.uploadInterrupted}</p>
      {/if}
      <Dialog.Footer>
        <Button variant="outline" disabled={completing} onclick={cancel}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy || !file || !parsed.ok}>
          {resumeId === undefined ? submitLabel : i18n.t.objects.resume}
        </Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
