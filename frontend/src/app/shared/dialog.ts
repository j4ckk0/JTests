import { TextPipe } from '@jtools/web';
import { Component, DestroyRef, ElementRef, afterNextRender, inject, input, output } from '@angular/core';

/**
 * A dialog over the page, as the menu bar's own are: a title, × to close it, the page dimmed behind and inert (the
 * page's frame makes it so). Escape and a click beside it close it too — not while it is locked: something under way
 * that closing would lose. Its first field or button has the focus, never a danger one; closed, the focus goes back
 * where it was.
 */
@Component({
  selector: 'app-dialog',
  imports: [TextPipe],
  host: { '(document:keydown.escape)': 'escape($event)' },
  template: `
    <div class="modal" (click)="beside($event)">
      <div class="dialog" [class.wide]="wide()" role="dialog" aria-modal="true" [attr.aria-label]="title()">
        <div class="dialog-head">
          <b>{{ title() }}</b>
          <button type="button" class="close" [title]="'common.close' | t" [attr.aria-label]="'common.close' | t" (click)="close()" [disabled]="locked()">×</button>
        </div>
        <div class="dialog-body"><ng-content /></div>
      </div>
    </div>
  `,
})
export class Dialog {
  readonly title = input.required<string>();
  /** Something under way that closing would lose: ×, Escape and a click beside do nothing meanwhile. */
  readonly locked = input(false);
  readonly wide = input(false);
  readonly closed = output<void>();
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    const opener = document.activeElement as HTMLElement | null;
    afterNextRender(() => {
      const first = this.element.nativeElement.querySelector<HTMLElement>(
        '.dialog-body :is(input, select, textarea, button, a[href]):not([disabled]):not(.danger)',
      );
      first?.focus();
    });
    // once the page behind is no longer inert
    inject(DestroyRef).onDestroy(() => setTimeout(() => opener?.focus()));
  }

  /** Escape closes it, but not the one an input method uses to drop what it composes. */
  protected escape(event: Event): void {
    if (!(event as KeyboardEvent).isComposing) this.close();
  }

  protected close(): void {
    if (!this.locked()) this.closed.emit();
  }

  protected beside(event: MouseEvent): void {
    if (event.target === event.currentTarget) this.close();
  }
}
