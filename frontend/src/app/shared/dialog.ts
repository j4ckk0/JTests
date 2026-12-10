import { Component, ElementRef, afterNextRender, inject, input, output } from '@angular/core';

/**
 * A dialog over the page, as the menu bar's own are: a title, × to close it, the page dimmed behind. Escape and a click
 * beside it close it too — not while it is locked: something under way that closing would lose. Its first field, or
 * button, has the focus.
 */
@Component({
  selector: 'app-dialog',
  host: { '(document:keydown.escape)': 'close()' },
  template: `
    <div class="modal" (click)="beside($event)">
      <div class="dialog" [class.wide]="wide()" role="dialog" aria-modal="true" [attr.aria-label]="title()">
        <div class="dialog-head">
          <b>{{ title() }}</b>
          <button type="button" class="close" title="Close" aria-label="Close" (click)="close()" [disabled]="locked()">×</button>
        </div>
        <div class="dialog-body"><ng-content /></div>
      </div>
    </div>
  `,
})
export class Dialog {
  readonly title = input.required<string>();
  /** Something under way that closing would lose: × , Escape and a click beside do nothing meanwhile. */
  readonly locked = input(false);
  readonly wide = input(false);
  readonly closed = output<void>();
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    afterNextRender(() => {
      const first = this.element.nativeElement.querySelector<HTMLElement>('.dialog-body :is(input, select, textarea, button):not([disabled])');
      first?.focus();
    });
  }

  protected close(): void {
    if (!this.locked()) this.closed.emit();
  }

  protected beside(event: MouseEvent): void {
    if (event.target === event.currentTarget) this.close();
  }
}
