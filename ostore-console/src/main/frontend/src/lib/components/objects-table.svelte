<script lang="ts">
  import type { ObjectSummary } from '$lib/api/client';
  import ObjectStatusBadge from '$lib/components/object-status-badge.svelte';
  import ResourceId from '$lib/components/resource-id.svelte';
  import TableCard from '$lib/components/table-card.svelte';
  import * as Table from '$lib/components/ui/table/index.js';
  import { formatDateTime, formatSize } from '$lib/format';
  import { i18n } from '$lib/i18n/i18n.svelte';

  /** Objets d'un bucket ou d'une transaction ; href donne la fiche d'un objet selon d'où l'on vient. */
  let { objects, href }: { objects: ObjectSummary[]; href: (id: string) => string } = $props();
</script>

<TableCard>
  <Table.Root>
    <Table.Header>
      <Table.Row>
        <Table.Head>{i18n.t.common.name}</Table.Head>
        <Table.Head>{i18n.t.common.id}</Table.Head>
        <Table.Head>{i18n.t.common.size}</Table.Head>
        <Table.Head>{i18n.t.objects.contentType}</Table.Head>
        <Table.Head>{i18n.t.common.status}</Table.Head>
        <Table.Head>{i18n.t.common.updatedAt}</Table.Head>
      </Table.Row>
    </Table.Header>
    <Table.Body>
      {#each objects as object (object.id)}
        <Table.Row>
          <Table.Cell class="max-w-xs truncate">
            <a class="text-primary font-medium hover:underline" href={href(object.id ?? '')}>
              {object.name || i18n.t.common.noName}
            </a>
          </Table.Cell>
          <Table.Cell><ResourceId id={object.id} /></Table.Cell>
          <Table.Cell class="tabular-nums">{formatSize(object.size ?? 0, i18n.locale)}</Table.Cell>
          <Table.Cell class="text-muted-foreground">{object.contentType}</Table.Cell>
          <Table.Cell><ObjectStatusBadge status={object.status} /></Table.Cell>
          <Table.Cell class="text-muted-foreground">{formatDateTime(object.updatedAt, i18n.locale)}</Table.Cell>
        </Table.Row>
      {/each}
    </Table.Body>
  </Table.Root>
</TableCard>
