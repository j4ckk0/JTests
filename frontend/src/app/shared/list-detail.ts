import { Component } from '@angular/core';

/**
 * A view's list beside the details of the item chosen in it, as Suites, Tests, Sites and Runs show them: the list at
 * the left, the details at the right; one above the other in a narrow window.
 */
@Component({
  selector: 'app-list-detail',
  template: `
    <div class="list"><ng-content select="[list]" /></div>
    <div class="detail"><ng-content select="[detail]" /></div>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: minmax(16rem, 22rem) minmax(0, 1fr);
      gap: 1rem;
      align-items: start;
    }
    @media (max-width: 900px) {
      :host {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class ListDetail {}
