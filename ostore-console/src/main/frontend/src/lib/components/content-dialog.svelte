<script lang="ts">
  import { untrack } from 'svelte';
  import type { ContentUpload } from '$lib/api/objects';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import { Textarea } from '$lib/components/ui/textarea/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { type Metadata, formatMetadata, parseMetadata } from '$lib/metadata';

  /**
   * Choix d'un fichier, de son nom (prérempli avec celui du fichier, modifiable) et de ses métadonnées, pour un dépôt
   * ou un remplacement. onsubmit renvoie true quand l'envoi a réussi : la fenêtre se ferme alors.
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
    onsubmit: (upload: ContentUpload) => Promise<boolean>;
  } = $props();

  let files = $state<FileList | undefined>();
  let name = $state('');
  let metadataText = $state('');
  let busy = $state(false);

  const parsed = $derived(parseMetadata(metadataText));
  const file = $derived(files?.[0]);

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

  async function submit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (!file || !parsed.ok) {
      return;
    }

    busy = true;
    try {
      open = !(await onsubmit({ file, name, metadata: parsed.metadata }));
    } finally {
      busy = false;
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
        <Input id="content-file" type="file" required bind:files onchange={onFileChosen} />
      </div>
      <div class="grid gap-2">
        <Label for="content-name">{i18n.t.common.name}</Label>
        <Input id="content-name" bind:value={name} />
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
          bind:value={metadataText}
        />
        <p id="content-metadata-hint" class={parsed.ok ? 'text-muted-foreground text-sm' : 'text-destructive text-sm'}>
          {parsed.ok ? i18n.t.objects.metadataHint : i18n.t.objects.metadataInvalid(parsed.line)}
        </p>
      </div>
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (open = false)} disabled={busy}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy || !file || !parsed.ok}>{submitLabel}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
