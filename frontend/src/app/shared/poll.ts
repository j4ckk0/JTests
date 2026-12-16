import { DestroyRef, effect, inject, untracked } from '@angular/core';

/**
 * While {@code underWay()} says so, {@code read()} again {@code ms} after each change it tracks: the state read
 * decides whether to go on, and a read that fails, changing nothing, ends it. Called where inject() is allowed.
 */
export function readAgainWhile(underWay: () => boolean, read: () => void, ms: number): void {
  effect((onCleanup) => {
    if (!underWay()) return;
    const timer = setTimeout(() => untracked(read), ms);
    onCleanup(() => clearTimeout(timer));
  });
}

/**
 * Every {@code ms}, {@code read()} when {@code underWay()} says so, until the view is destroyed: a read that fails is
 * tried again. Called where inject() is allowed.
 */
export function readEveryWhile(underWay: () => boolean, read: () => void, ms: number): void {
  const timer = setInterval(() => {
    if (underWay()) read();
  }, ms);
  inject(DestroyRef).onDestroy(() => clearInterval(timer));
}
