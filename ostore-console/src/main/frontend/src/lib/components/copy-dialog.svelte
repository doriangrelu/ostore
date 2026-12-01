<script lang="ts">
  import { goto } from '$app/navigation';
  import { resolve } from '$app/paths';
  import { toast } from 'svelte-sonner';
  import { api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Select from '$lib/components/ui/select/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Copie d'un objet vers un bucket au choix (celui de la source par défaut), puis ouverture de la copie. */
  let {
    open = $bindable(false),
    id,
    sourceBucket,
  }: { open?: boolean; id: string; sourceBucket?: string } = $props();

  let buckets = $state<string[]>([]);
  let target = $state('');
  let name = $state('');
  let busy = $state(false);

  async function loadBuckets(): Promise<void> {
    const result = await attempt(() => api.GET('/api/v1/buckets'));
    if (result?.data) {
      buckets = (result.data.buckets ?? []).flatMap((bucket) => (bucket.name ? [bucket.name] : []));
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  async function copy(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    busy = true;
    try {
      const body = { targetBucket: target || undefined, name: name.trim() || undefined };
      const result = await attempt(() => api.POST('/api/v1/objects/{id}/copy', { params: { path: { id } }, body }));
      if (!result?.data) {
        if (result) {
          notifyProblem(result.error, result.response);
        }
        return;
      }

      toast.success(i18n.t.objects.copied);
      open = false;
      const copyBucket = target || sourceBucket;
      const query = copyBucket ? `?bucket=${encodeURIComponent(copyBucket)}` : '';
      await goto(`${resolve('/objects/[id]', { id: result.data.id ?? '' })}${query}`);
    } finally {
      busy = false;
    }
  }

  $effect(() => {
    if (open) {
      target = sourceBucket ?? '';
      name = '';
      loadBuckets();
    }
  });
</script>

<Dialog.Root bind:open>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{i18n.t.objects.copyTitle}</Dialog.Title>
    </Dialog.Header>
    <form class="grid gap-4" onsubmit={copy}>
      <div class="grid gap-2">
        <Label for="copy-target">{i18n.t.objects.targetBucket}</Label>
        <Select.Root type="single" bind:value={target}>
          <Select.Trigger id="copy-target" class="w-full">{target || i18n.t.objects.sameBucket}</Select.Trigger>
          <Select.Content>
            {#each buckets as bucket (bucket)}
              <Select.Item value={bucket} label={bucket} />
            {/each}
          </Select.Content>
        </Select.Root>
      </div>
      <div class="grid gap-2">
        <Label for="copy-name">{i18n.t.objects.copyName}</Label>
        <Input id="copy-name" bind:value={name} />
      </div>
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (open = false)} disabled={busy}>{i18n.t.common.cancel}</Button>
        <Button type="submit" disabled={busy}>{i18n.t.objects.copy}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>
