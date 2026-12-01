import { type ClassValue, clsx } from 'clsx';
import { twMerge } from 'tailwind-merge';

/** Fusionne des classes Tailwind : les dernières l'emportent sur les classes en conflit (shadcn-svelte). */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

// Types utilitaires attendus par les composants copiés de shadcn-svelte.
export type WithoutChild<T> = T extends { child?: any } ? Omit<T, 'child'> : T;
export type WithoutChildren<T> = T extends { children?: any } ? Omit<T, 'children'> : T;
export type WithoutChildrenOrChild<T> = WithoutChildren<WithoutChild<T>>;
export type WithElementRef<T, U extends HTMLElement = HTMLElement> = T & { ref?: U | null };
