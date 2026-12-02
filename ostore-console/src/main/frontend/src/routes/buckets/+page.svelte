<script lang="ts">
  import { resolve } from '$app/paths';
  import DatabaseIcon from '@lucide/svelte/icons/database';
  import PlusIcon from '@lucide/svelte/icons/plus';
  import Trash2Icon from '@lucide/svelte/icons/trash-2';
  import { onMount } from 'svelte';
  import { toast } from 'svelte-sonner';
  import { type Bucket, api } from '$lib/api/client';
  import { attempt, notifyProblem } from '$lib/api/problem';
  import ConfirmDialog from '$lib/components/confirm-dialog.svelte';
  import EmptyState from '$lib/components/empty-state.svelte';
  import PageHeader from '$lib/components/page-header.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import { Button } from '$lib/components/ui/button/index.js';
  import * as Dialog from '$lib/components/ui/dialog/index.js';
  import { Input } from '$lib/components/ui/input/index.js';
  import { Label } from '$lib/components/ui/label/index.js';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  let buckets = $state<Bucket[] | undefined>();
  let creating = $state(false);
  let newName = $state('');
  let toDelete = $state<string | undefined>();
  let confirmOpen = $state(false);

  async function load(): Promise<void> {
    const result = await attempt(() => api.GET('/api/v1/buckets'));
    if (result?.data) {
      buckets = result.data.buckets ?? [];
    } else if (result) {
      notifyProblem(result.error, result.response);
    }
  }

  async function create(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const name = newName.trim();
    const result = await attempt(() => api.POST('/api/v1/buckets', { body: { name } }));
    if (!result) {
      return;
    }
    if (result.error) {
      notifyProblem(result.error, result.response);
      return;
    }

    toast.success(i18n.t.buckets.created(name));
    creating = false;
    newName = '';
    await load();
  }

  function askDelete(name: string): void {
    toDelete = name;
    confirmOpen = true;
  }

  async function remove(): Promise<void> {
    const name = toDelete;
    if (!name) {
      return;
    }

    const result = await attempt(() => api.DELETE('/api/v1/buckets/{name}', { params: { path: { name } } }));
    if (result?.error) {
      notifyProblem(result.error, result.response);
    } else if (result) {
      toast.success(i18n.t.buckets.deleted(name));
      await load();
    }
  }

  onMount(load);
</script>

<PageHeader icon={DatabaseIcon} title={i18n.t.buckets.title} description={i18n.t.buckets.subtitle}>
  {#snippet actions()}
    <Button onclick={() => (creating = true)}><PlusIcon />{i18n.t.buckets.create}</Button>
  {/snippet}
</PageHeader>

{#if buckets === undefined}
  <p class="text-muted-foreground">{i18n.t.common.loading}</p>
{:else if buckets.length === 0}
  <EmptyState icon={DatabaseIcon} text={i18n.t.buckets.empty} />
{:else}
  <TableCard>
    <Table.Root>
      <Table.Header>
        <Table.Row>
          <Table.Head>{i18n.t.common.name}</Table.Head>
          <Table.Head>{i18n.t.common.id}</Table.Head>
          <Table.Head>{i18n.t.common.createdAt}</Table.Head>
          <Table.Head class="w-0 text-right">{i18n.t.common.actions}</Table.Head>
        </Table.Row>
      </Table.Header>
      <Table.Body>
        {#each buckets as bucket (bucket.id)}
          <Table.Row>
            <Table.Cell>
              <a class="text-primary font-medium hover:underline" href={resolve('/buckets/[name]', { name: bucket.name ?? '' })}>
                {bucket.name}
              </a>
            </Table.Cell>
            <Table.Cell><ResourceId id={bucket.id} /></Table.Cell>
            <Table.Cell>{formatDateTime(bucket.createdAt, i18n.locale)}</Table.Cell>
            <Table.Cell class="text-right">
              <Button
                variant="ghost"
                size="icon"
                aria-label={i18n.t.common.delete}
                title={i18n.t.common.delete}
                onclick={() => askDelete(bucket.name ?? '')}
              >
                <Trash2Icon />
              </Button>
            </Table.Cell>
          </Table.Row>
        {/each}
      </Table.Body>
    </Table.Root>
  </TableCard>
{/if}

<Dialog.Root bind:open={creating}>
  <Dialog.Content>
    <Dialog.Header>
      <Dialog.Title>{i18n.t.buckets.createTitle}</Dialog.Title>
    </Dialog.Header>
    <form class="grid gap-4" onsubmit={create}>
      <div class="grid gap-2">
        <Label for="bucket-name">{i18n.t.common.name}</Label>
        <Input id="bucket-name" required minlength={3} maxlength={63} bind:value={newName} />
        <p class="text-muted-foreground text-sm">{i18n.t.buckets.nameHint}</p>
      </div>
      <Dialog.Footer>
        <Button variant="outline" onclick={() => (creating = false)}>{i18n.t.common.cancel}</Button>
        <Button type="submit">{i18n.t.common.create}</Button>
      </Dialog.Footer>
    </form>
  </Dialog.Content>
</Dialog.Root>

<ConfirmDialog
  bind:open={confirmOpen}
  title={i18n.t.buckets.deleteTitle(toDelete ?? '')}
  description={i18n.t.buckets.deleteText}
  confirmLabel={i18n.t.common.delete}
  onconfirm={remove}
/>
