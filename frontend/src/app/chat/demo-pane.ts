import { Component, inject, input, output } from '@angular/core';
import { ApiService, GuideState, SavedTest } from '../api.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { ChatDraftService } from './chat-draft.service';

/**
 * The chat's Demo mode: a saved test chosen among the site's — those it can show —, then shown in the chat's browser,
 * one step per Next, each step's expected result checked. Each call answers the chat's whole state, given back to it.
 */
@Component({
  selector: 'app-demo-pane',
  template: `
    <div class="stack">
      @if (state()?.demo; as demo) {
        <p><strong>{{ demo.test }}</strong> · <span class="muted">{{ demo.request }}</span></p>
        <ol class="demo-steps">
          @if (demo.hasLogin) {
            <li class="done"><span class="number">{{ demo.loginStep }}</span> Log in <span class="muted">— done as the demo started</span></li>
          }
          @for (step of demo.steps; track step.number) {
            <li [class.current]="step.number === demo.current" [class.done]="demo.current === 0 ? !demo.failure : step.number < demo.current">
              <span class="number">{{ step.number }}</span>
              {{ step.caption }} <code>{{ step.shown }}</code>
              @if (step.expected; as expected) {
                <div class="expected"><span class="badge passed">expected</span> {{ expected.caption }} <code>{{ expected.shown }}</code></div>
              }
              @if (step.number === demo.current) {
                <div class="muted">Highlighted in the browser window: Next does it, then checks its expected result.</div>
              }
            </li>
          }
        </ol>
        @if (demo.failure) {
          <p class="error" role="alert">{{ demo.failure }}</p>
        } @else if (demo.over) {
          <p class="ok">Every step was done, and its expected result held.</p>
        }
        <div class="row">
          <button type="button" (click)="demoNext()" [disabled]="!!call.busy() || demo.over || state()?.connection !== 'logged-in'">Next</button>
          <button type="button" class="secondary" (click)="stopDemo()" [disabled]="!!call.busy()">Stop the demo</button>
        </div>
      } @else {
        <p class="muted">Shows a saved test in the browser window, one step at a time: each step highlighted with its explanation, done when you click Next, its expected result checked.</p>
        <label class="field">
          The test to show
          <select [value]="chosenTest()" (change)="chosenTest.set(value($event))">
            <option value="">Choose a test…</option>
            @for (test of tests(); track test.name) {
              <option [value]="test.name" [disabled]="!!whyNoDemo(test)">{{ test.name }}{{ whyNoDemo(test) ? ' (' + whyNoDemo(test) + ')' : '' }}</option>
            }
          </select>
        </label>
        <div class="row"><button type="button" (click)="startDemo()" [disabled]="!!call.busy() || !chosenTest()">Start the demo</button></div>
      }
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing }}</p>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </div>  `,
  styleUrl: './panes.css',
})
export class DemoPane {
  /** The chat's state: its demo, when one is under way. */
  readonly state = input<GuideState | undefined>(undefined);
  /** The site's tests, to choose from. */
  readonly tests = input<SavedTest[]>([]);
  /** The chat's state as a call answered it. */
  readonly changed = output<GuideState>();
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  private readonly draft = inject(ChatDraftService);
  protected readonly chosenTest = this.draft.chosenTest;
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;

  /** Why a test cannot be shown in Demo; empty when it can. */
  protected whyNoDemo(test: SavedTest): string {
    if (test.byHand) return 'written by hand';
    if (!test.hasPlan) return 'no plan kept';
    if (test.editedByHand) return 'edited by hand since';
    return '';
  }

  protected startDemo(): void {
    if (this.state()?.steps.length && !confirm('Start the demo? The steps of the test being built are dropped unless you saved it.')) return;
    this.call.send('Opening the site for the demo…', this.api.startDemo(this.selection.selectedId(), this.chosenTest()), (state) => this.changed.emit(state));
  }

  protected demoNext(): void {
    this.call.send('Doing the step…', this.api.demoNext(), (state) => this.changed.emit(state));
  }

  protected stopDemo(): void {
    this.call.send('…', this.api.stopDemo(), (state) => this.changed.emit(state));
  }
}
