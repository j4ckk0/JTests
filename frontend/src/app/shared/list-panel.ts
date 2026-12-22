import { Component, input, model, output } from '@angular/core';
import { valueOf } from './view-call';

/**
 * A view's list: its title, + New … to create one at the top, a filter when the view asks for one — and while it
 * filters —, then its rows (the view's, with the classes items and item). Every list is shown so.
 */
@Component({
  selector: 'app-list-panel',
  template: `
    <section class="panel stack-tight" [attr.aria-label]="title()">
      <div class="row">
        <h2>{{ title() }}</h2>
        <span class="grow"></span>
        <!-- another way to make one, beside the create button: Suites' from a document -->
        <ng-content select="[panel-action]" />
        @if (newLabel()) {
          <button type="button" (click)="create.emit()">{{ newLabel() }}</button>
        }
      </div>
      @if (filterable() || filter()) {
        <input type="search" [value]="filter()" (input)="filter.set(value($event))" [placeholder]="filterLabel()"
               [attr.aria-label]="filterLabel()" />
      }
      <ng-content />
    </section>
  `,
  styles: `
    h2 {
      margin: 0;
    }
  `,
})
export class ListPanel {
  /** Its title, its create button's and its filter's words: in the page's language, the view's texts. */
  readonly title = input.required<string>();
  /** The create button's words, "+ New suite"; none, no button. */
  readonly newLabel = input('');
  /** "Filter the tests". */
  readonly filterLabel = input('');
  readonly filterable = input(false);
  readonly filter = model('');
  readonly create = output<void>();
  protected readonly value = valueOf;
}
