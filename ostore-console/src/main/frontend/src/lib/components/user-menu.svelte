<script lang="ts">
  import LogOutIcon from '@lucide/svelte/icons/log-out';
  import UserIcon from '@lucide/svelte/icons/user';
  import { toast } from 'svelte-sonner';
  import { CSRF_HEADER, csrfToken } from '$lib/api/client';
  import { buttonVariants } from '$lib/components/ui/button/index.js';
  import * as DropdownMenu from '$lib/components/ui/dropdown-menu/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { identity } from '$lib/identity.svelte';

  /**
   * Déconnexion (ADR-0008 §4) : OStore ferme la session et répond l'adresse où aller, la déconnexion du fournisseur
   * s'il la propose ; un `fetch` ne pourrait pas suivre cette redirection lui-même.
   */
  async function signOut(): Promise<void> {
    const token = csrfToken();
    const response = await fetch('/console/logout', {
      method: 'POST',
      headers: token === undefined ? {} : { [CSRF_HEADER]: token },
    });
    if (!response.ok) {
      toast.error(i18n.t.session.signOutFailed);
      return;
    }
    const { redirect } = (await response.json()) as { redirect: string };
    window.location.assign(redirect);
  }
</script>

<DropdownMenu.Root>
  <DropdownMenu.Trigger
    class={buttonVariants({ variant: 'ghost', size: 'sm' })}
    aria-label={i18n.t.session.menu}
    title={i18n.t.session.menu}
  >
    <UserIcon />
    <span class="max-w-40 truncate">{identity.name}</span>
  </DropdownMenu.Trigger>
  <DropdownMenu.Content align="end">
    <DropdownMenu.Label class="text-muted-foreground font-normal">{identity.name}</DropdownMenu.Label>
    <DropdownMenu.Separator />
    <DropdownMenu.Item onSelect={signOut}>
      <LogOutIcon />
      {i18n.t.session.signOut}
    </DropdownMenu.Item>
  </DropdownMenu.Content>
</DropdownMenu.Root>
