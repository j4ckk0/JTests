import { Component, DestroyRef, inject, input, model } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { TextPipe, TextsService, apiErrorMessage } from '@jtools/web';
import { Subject, catchError, map, of, switchMap, timer } from 'rxjs';
import { ApiService } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { valueOf } from './view-call';

/**
 * A new test's or suite's name, checked by the server as it is typed: its rule under it, or why the server refuses it
 * — a Java class name, not one the site has already. The view creates only once it is accepted (refusal null, checking
 * false); the server refuses again what the page let through.
 */
@Component({
  selector: 'app-name-field',
  imports: [TextPipe],
  template: `
    <label class="field">
      {{ label() || ('name.label' | t) }}
      <input [value]="value()" (input)="type(valueOf($event))" [class.invalid]="!!refusal()" [placeholder]="placeholder()"
             autocomplete="off" />
    </label>
    @if (refusal(); as why) {
      <p class="field-error" role="alert">{{ why }}</p>
    } @else {
      <p class="muted small">{{ 'name.rule' | t: examples() }}</p>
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
  /** Its label, in the page's language; none, Name. */
  readonly label = input('');
  readonly placeholder = input('');
  readonly examples = input('Smoke, Checkout2'); // names
  readonly value = model('');
  /** Why the server refuses the name typed; null once it takes it, or while nothing is typed. */
  readonly refusal = model<string | null>(null);
  /** The server is asked about the name last typed: until it answers, the name is neither taken nor refused. */
  readonly checking = model(false);
  private readonly api = inject(ApiService);
  private readonly texts = inject(TextsService);
  private readonly selection = inject(SiteSelectionService);
  private readonly typed = new Subject<string>();
  protected readonly valueOf = valueOf;

  constructor() {
    // each name typed cancels the check of the one before, even one already asked: an answer is always the last name's
    this.typed
      .pipe(
        switchMap((name) =>
          !name.trim()
            ? of(null)
            : timer(250).pipe(
                switchMap(() => this.api.nameRefusal(this.selection.selectedId(), name)),
                map((answer) => answer.refusal),
                catchError((error) => of(this.texts.t('name.unchecked', apiErrorMessage(error, this.texts.t('app.unreachable'))))),
              ),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((refusal) => {
        this.refusal.set(refusal);
        this.checking.set(false);
      });
  }

  protected type(name: string): void {
    this.value.set(name);
    this.checking.set(true);
    this.typed.next(name);
  }
}
