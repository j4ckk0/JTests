import { Component, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, SavedTest } from '../api.service';
import { CodeView } from '../shared/code-view';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A test, or a suite: its Java source — what runs —, run it, delete it. */
@Component({
  selector: 'app-test-detail',
  imports: [RouterLink, CodeView],
  template: `
    <p><a routerLink="/tests">← Tests</a></p>
    <h1>{{ name() }}</h1>
    <section class="panel stack">
      @if (test(); as test) {
        <p>
          {{ test.byHand ? 'Written by hand.' : test.request }}
          @if (test.checks === 0) {
            <span class="badge failed">no check: it can only fail on an element it does not find</span>
          }
        </p>
      }
      <div class="row">
        <button type="button" (click)="startRun()" [disabled]="!!call.busy()">Run</button>
        <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> watch the browser</label>
        <button type="button" class="danger" (click)="remove()" [disabled]="!!call.busy()">Delete</button>
      </div>
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing }}</p>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      @if (source(); as source) {
        <app-code-view [source]="source" [fileName]="name() + '.java'" />
        <p class="muted">The file JTests runs, in the workspace: change it there if you wish, it is compiled at each run.</p>
      }
    </section>
  `,
})
export class TestDetail {
  readonly name = input.required<string>();
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly source = signal('');
  protected readonly test = signal<SavedTest | undefined>(undefined);
  protected readonly watch = signal(false);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      const name = this.name();
      if (!site) return;
      this.call.send('Loading…', this.api.source(site, name), (answer) => this.source.set(answer.source));
      this.api.tests(site).subscribe((tests) => this.test.set(tests.find((test) => test.name === name)));
    });
  }

  protected startRun(): void {
    this.call.send('Starting the run…', this.api.startRun(this.selection.selectedId(), [this.name()], '', this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected remove(): void {
    if (!confirm(`Delete ${this.name()}? Its Java file goes too.`)) return;
    this.call.send('Deleting…', this.api.deleteTest(this.selection.selectedId(), this.name()), () => void this.router.navigate(['/tests']));
  }
}
