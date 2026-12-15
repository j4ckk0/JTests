import { Component, input } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ViewCall } from './view-call';

/** What a view's call is doing, or why it was refused: one place for both, under the actions. */
@Component({
  selector: 'app-call-status',
  imports: [TextPipe],
  template: `
    @if (call().busy(); as doing) {
      <p class="busy" role="status">{{ doing | t }}</p>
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
