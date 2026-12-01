<script lang="ts">
  import LanguagesIcon from '@lucide/svelte/icons/languages';
  import { buttonVariants } from '$lib/components/ui/button/index.js';
  import * as DropdownMenu from '$lib/components/ui/dropdown-menu/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
  import { LOCALES, type Locale } from '$lib/i18n/messages';

  function choose(value: string): void {
    i18n.set(value as Locale);
  }
</script>

<DropdownMenu.Root>
  <DropdownMenu.Trigger
    class={buttonVariants({ variant: 'ghost', size: 'icon' })}
    aria-label={i18n.t.locale.label}
    title={i18n.t.locale.label}
  >
    <LanguagesIcon />
  </DropdownMenu.Trigger>
  <DropdownMenu.Content align="end">
    <DropdownMenu.RadioGroup value={i18n.locale} onValueChange={choose}>
      {#each LOCALES as locale (locale)}
        <DropdownMenu.RadioItem value={locale}>{i18n.t.locale[locale]}</DropdownMenu.RadioItem>
      {/each}
    </DropdownMenu.RadioGroup>
  </DropdownMenu.Content>
</DropdownMenu.Root>
