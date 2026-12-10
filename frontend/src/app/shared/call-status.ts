import { Component, input } from '@angular/core';
import { ViewCall } from './view-call';

/** What a view's call is doing, or why it was refused: always under the actions, in the same words' place. */
@Component({
  selector: 'app-call-status',
  template: `
    @if (call().busy(); as doing) {
      <p class="busy" role="status">{{ doing }}</p>
    }
    @if (call().error(); as error) {
      <p class="error" role="alert">{{ error }}</p>
    }
  `,
  styles: `
    :host {
      display: contents;
    }
    p {
      margin: 0;
    }
  `,
})
export class CallStatus {
  readonly call = input.required<ViewCall>();
}
