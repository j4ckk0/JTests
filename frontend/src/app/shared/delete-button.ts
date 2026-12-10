import { Component, effect, input, output, signal, untracked } from '@angular/core';

/**
 * Delete, asked again in the page, never in a browser's dialog: what goes and what goes with it, then Delete or Keep
 * it. Every deletion is asked so.
 */
@Component({
  selector: 'app-delete-button',
  template: `
    @if (asking()) {
      <span class="confirm" role="alert">
        Delete {{ what() }}? {{ consequence() }}
        <button type="button" class="danger" (click)="confirm()">Delete</button>
        <button type="button" class="secondary" (click)="asking.set(false)">Keep it</button>
      </span>
    } @else {
      <button type="button" class="danger" (click)="asking.set(true)" [disabled]="disabled()" [title]="'Delete ' + what()">{{ label() }}</button>
    }
  `,
})
export class DeleteButton {
  /** What goes, as the question names it: "the suite Smoke". */
  readonly what = input.required<string>();
  /** What goes with it, or stays: "Its tests stay." */
  readonly consequence = input('');
  readonly label = input('Delete');
  readonly disabled = input(false);
  readonly confirmed = output<void>();
  protected readonly asking = signal(false);

  constructor() {
    // another item shown: the question was about the one before
    effect(() => {
      this.what();
      untracked(() => this.asking.set(false));
    });
  }

  protected confirm(): void {
    this.asking.set(false);
    this.confirmed.emit();
  }
}
