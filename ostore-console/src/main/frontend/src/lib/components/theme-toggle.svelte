<script lang="ts">
  import MoonIcon from '@lucide/svelte/icons/moon';
  import SunIcon from '@lucide/svelte/icons/sun';
  import { toggleMode } from 'mode-watcher';
  import { Button } from '$lib/components/ui/button/index.js';
  import { i18n } from '$lib/i18n/i18n.svelte';
</script>

<!-- Thème du système par défaut (mode-watcher) ; la bascule l'impose ensuite. -->
<Button variant="ghost" size="icon" onclick={toggleMode} aria-label={i18n.t.theme.toggle} title={i18n.t.theme.toggle}>
  <SunIcon class="scale-100 rotate-0 transition-all dark:scale-0 dark:-rotate-90" />
  <MoonIcon class="absolute scale-0 rotate-90 transition-all dark:scale-100 dark:rotate-0" />
</Button>
