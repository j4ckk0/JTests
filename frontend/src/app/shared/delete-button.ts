import { Component, ElementRef, Injector, afterNextRender, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';

/**
 * Delete, asked again in the page — a browser's confirm() can be blocked —: what goes and what goes with it, then
 * Delete or Keep it, the keyboard's focus on Keep it. Every deletion of a site, test, suite or model is asked so.
 */
@Component({
  selector: 'app-delete-button',
  template: `
    @if (asking()) {
      <span class="confirm" role="alert">
        Delete {{ what() }}? {{ consequence() }}
        <button type="button" class="danger" (click)="confirm()" [disabled]="disabled()">Delete</button>
        <button #keepRef type="button" class="secondary" (click)="keepIt()">Keep it</button>
      </span>
    } @else {
      <button #askRef type="button" class="danger" (click)="ask()" [disabled]="disabled()" [title]="'Delete ' + what()">{{ label() }}</button>
    }
  `,
  styles: `
    .confirm {
      white-space: normal;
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
  private readonly keepButton = viewChild<ElementRef<HTMLButtonElement>>('keepRef');
  private readonly askButton = viewChild<ElementRef<HTMLButtonElement>>('askRef');
  private readonly injector = inject(Injector);

  constructor() {
    // another item shown: the question was about the one before
    effect(() => {
      this.what();
      untracked(() => this.asking.set(false));
    });
  }

  protected ask(): void {
    this.asking.set(true);
    afterNextRender(() => this.keepButton()?.nativeElement.focus(), { injector: this.injector });
  }

  protected keepIt(): void {
    this.asking.set(false);
    afterNextRender(() => this.askButton()?.nativeElement.focus(), { injector: this.injector });
  }

  protected confirm(): void {
    this.asking.set(false);
    this.confirmed.emit();
  }
}
