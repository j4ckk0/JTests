import { Component, DestroyRef, inject, input, model } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime, of, switchMap } from 'rxjs';
import { ApiService } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { valueOf } from './view-call';

/**
 * The name of a test or suite being created, as Build asks it: its rule said under it, then, as it is typed, why the
 * server refuses it — a Java class name, not one the site has already. The view creates only once it is taken.
 */
@Component({
  selector: 'app-name-field',
  template: `
    <label class="field">
      {{ label() }}
      <input [value]="value()" (input)="type(valueOf($event))" [class.invalid]="!!refusal()" [placeholder]="placeholder()"
             autocomplete="off" />
    </label>
    @if (refusal(); as why) {
      <p class="field-error" role="alert">{{ why }}</p>
    } @else {
      <p class="muted small">A capital letter first, then letters and digits only: {{ examples() }}.</p>
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
    }
    input.invalid {
      border-color: var(--error);
      outline-color: var(--error);
    }
    .field-error {
      margin: 0;
      color: var(--error);
      font-size: 0.85rem;
    }
    .small {
      margin: 0;
      font-size: 0.85rem;
    }
  `,
})
export class NameField {
  readonly label = input('Name');
  readonly placeholder = input('');
  readonly examples = input('Smoke, Checkout2');
  readonly value = model('');
  /** Why the server refuses the name typed; null once it takes it, or while nothing is typed. */
  readonly refusal = model<string | null>(null);
  /** The server is asked about the name last typed: until it answers, the name is neither taken nor refused. */
  readonly checking = model(false);
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  private readonly typed = new Subject<string>();
  protected readonly valueOf = valueOf;

  constructor() {
    this.typed
      .pipe(
        debounceTime(250),
        switchMap((name) => (name.trim() ? this.api.nameRefusal(this.selection.selectedId(), name) : of({ refusal: null }))),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((answer) => {
        this.refusal.set(answer.refusal);
        this.checking.set(false);
      });
  }

  protected type(name: string): void {
    this.value.set(name);
    this.checking.set(true);
    this.typed.next(name);
  }
}
