import { Component, Signal, computed, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { Observable } from 'rxjs';
import { ViewCall } from './view-call';

/**
 * The items checked in a list, by their key, to act on them together: run, export, delete. What is acted on is what
 * is checked and shown, in the list's order: a row the filter hides, or one gone from the list, is never acted on.
 */
export class CheckedItems {
  private readonly checked = signal<ReadonlySet<string>>(new Set());
  /** The checked keys the list shows, in its order. */
  readonly keys = computed(() => this.shown().filter((key) => this.checked().has(key)));
  readonly count = computed(() => this.keys().length);
  readonly allChecked = computed(() => this.shown().length > 0 && this.count() === this.shown().length);

  /** `shown`: the keys of the rows that can be checked, as the list shows them now. */
  constructor(readonly shown: Signal<readonly string[]>) {}

  has(key: string): boolean {
    return this.checked().has(key);
  }

  check(key: string, on: boolean): void {
    this.checked.update((keys) => {
      const next = new Set(keys);
      if (on) next.add(key);
      else next.delete(key);
      return next;
    });
  }

  /** Every row shown checked, or none of them: a row the filter hides keeps its box as it was. */
  checkAll(on: boolean): void {
    this.checked.update((keys) => {
      const next = new Set(keys);
      for (const key of this.shown()) {
        if (on) next.add(key);
        else next.delete(key);
      }
      return next;
    });
  }

  clear(): void {
    this.checked.set(new Set());
  }

  /**
   * Deletes the items checked, one after the other. At the first refusal it stops, the call saying why. Either way,
   * `after` is told which were deleted, so the view reads its list again.
   */
  deleteChecked(call: ViewCall, remove: (key: string) => Observable<unknown>, after: (deleted: string[]) => void): void {
    const keys = this.keys();
    const done = (deleted: string[]): void => {
      for (const key of deleted) this.check(key, false);
      after(deleted);
    };
    const next = (i: number): void => {
      if (i === keys.length) {
        call.busy.set(undefined);
        done(keys);
        return;
      }
      remove(keys[i]).subscribe({
        next: () => next(i + 1),
        error: (error) => {
          call.fail(error);
          done(keys.slice(0, i));
        },
      });
    };
    call.busy.set('common.deleting');
    call.error.set(undefined);
    next(0);
  }
}

/** Whether the page shows one of these items beside the list, or a page of one (/sites/shop/map): after a delete, it goes. */
export function showsOneOf(router: Router, links: string[][]): boolean {
  const matching = { paths: 'subset', queryParams: 'ignored', fragment: 'ignored', matrixParams: 'ignored' } as const;
  return links.some((link) => router.isActive(router.createUrlTree(link), matching));
}

/** What a checkbox says after its change. */
export function ticked(event: Event): boolean {
  return (event.target as HTMLInputElement).checked;
}

/** A list's "all" box above its rows: it checks every row shown, or none. Shown for two rows or more. */
@Component({
  selector: 'app-check-all',
  imports: [TextPipe],
  template: `
    @if (items().shown().length > 1) {
      <label class="inline">
        <input type="checkbox" [checked]="items().allChecked()" (change)="items().checkAll(ticked($event))" [attr.aria-label]="'list.chooseAll' | t" />
        {{ 'list.all' | t }}
      </label>
    }
  `,
  styles: `
    :host {
      color: var(--muted);
    }
  `,
})
export class CheckAll {
  readonly items = input.required<CheckedItems>();
  protected readonly ticked = ticked;
}
