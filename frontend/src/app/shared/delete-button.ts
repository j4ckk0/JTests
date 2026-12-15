import { TextPipe } from '@jtools/web';
import { Component, ElementRef, Injector, afterNextRender, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';

/**
 * Delete, asked again in the page — a browser's confirm() can be blocked —: what goes and what goes with it, then
 * Delete or Keep it, the keyboard's focus on Keep it. Every deletion of a site, test, suite or model is asked so. What
 * goes is a whole phrase of the page's texts, its article in it (delete.test: « the test {0} », « le test {0} »).
 */
@Component({
  selector: 'app-delete-button',
  imports: [TextPipe],
  template: `
    @if (asking()) {
      <span class="confirm" role="alert">
        {{ 'delete.ask' | t: what() }} {{ consequence() }}
        <button type="button" class="danger" (click)="confirm()" [disabled]="disabled()">{{ 'delete.label' | t }}</button>
        <button #keepRef type="button" class="secondary" (click)="keepIt()">{{ 'delete.keep' | t }}</button>
      </span>
    } @else {
      <button #askRef type="button" class="danger" (click)="ask()" [disabled]="disabled()" [title]="'delete.title' | t: what()">{{ label() || ('delete.label' | t) }}</button>
    }
  `,
  styles: `
    .confirm {
      white-space: normal;
    }
  `,
})
export class DeleteButton {
  /** What goes, as the question names it, in the page's language: "the suite Smoke" ('delete.suite' | t: name). */
  readonly what = input.required<string>();
  /** What goes with it, or stays, in the page's language: "Its tests stay." */
  readonly consequence = input('');
  /** The button's words; none, Delete in the page's language. */
  readonly label = input('');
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
