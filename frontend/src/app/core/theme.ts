import { Injectable, signal } from '@angular/core';

export type ThemeChoice = 'light' | 'dark' | 'system';
const STORAGE = 'cecloud.theme';

/** Applies the stored theme to <html>; called by main.ts before bootstrap so the page never flashes. */
export function applyStoredTheme(): ThemeChoice {
  const choice = readTheme();
  applyTheme(choice);
  return choice;
}

function readTheme(): ThemeChoice {
  try {
    const v = localStorage.getItem(STORAGE);
    return v === 'light' || v === 'dark' ? v : 'system';
  } catch {
    return 'system';
  }
}

function applyTheme(choice: ThemeChoice): void {
  const html = document.documentElement;
  html.classList.remove('light', 'dark');
  if (choice !== 'system') html.classList.add(choice);
}

@Injectable({ providedIn: 'root' })
export class Theme {
  readonly choice = signal<ThemeChoice>(readTheme());

  set(choice: ThemeChoice): void {
    this.choice.set(choice);
    applyTheme(choice);
    try {
      if (choice === 'system') localStorage.removeItem(STORAGE);
      else localStorage.setItem(STORAGE, choice);
    } catch { /* private mode */ }
  }
}
