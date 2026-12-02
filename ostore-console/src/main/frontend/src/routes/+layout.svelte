<script lang="ts">
  import '../app.css';
  import { ModeWatcher } from 'mode-watcher';
  import AppSidebar from '$lib/components/app-sidebar.svelte';
  import LocaleSwitch from '$lib/components/locale-switch.svelte';
  import ThemeToggle from '$lib/components/theme-toggle.svelte';
  import * as Sidebar from '$lib/components/ui/sidebar/index.js';
  import { Toaster } from '$lib/components/ui/sonner/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';

  let { children } = $props();

  $effect(() => {
    document.documentElement.lang = i18n.locale;
  });
</script>

<ModeWatcher />
<Toaster richColors closeButton />

<Sidebar.Provider>
  <AppSidebar />
  <Sidebar.Inset>
    <header
      class="bg-background/80 sticky top-0 z-10 flex h-14 items-center gap-2 border-b px-4 backdrop-blur supports-[backdrop-filter]:bg-background/60"
    >
      <Sidebar.Trigger aria-label={i18n.t.nav.toggleSidebar} />
      <div class="ml-auto flex items-center gap-1">
        <LocaleSwitch />
        <ThemeToggle />
      </div>
    </header>
    <main class="mx-auto flex w-full max-w-7xl flex-1 flex-col gap-5 p-4 md:p-8">
      {@render children()}
    </main>
  </Sidebar.Inset>
</Sidebar.Provider>
