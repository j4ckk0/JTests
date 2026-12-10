import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, SavedTest, Step, TestPlan } from '../api.service';
import { CodeView } from '../shared/code-view';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A step of the plan as the user edits it: which saved step it is, its explanation, whether it keeps its expected result. */
interface PlanRow {
  from: number;
  step: Step;
  caption: string;
  keepExpected: boolean;
}

/**
 * A test: its plan — its steps reordered, explained otherwise, deleted, an expected result dropped, its file written
 * again from it —, its Java source, what runs; run it, delete it.
 */
@Component({
  selector: 'app-test-detail',
  imports: [RouterLink, CodeView],
  template: `
    <p><a routerLink="/tests">← Tests</a></p>
    <h1>{{ name() }}</h1>
    <section class="panel stack">
      @if (test(); as test) {
        <p>
          {{ test.writtenByHand ? 'Written by hand.' : test.request }}
          @if (test.checks === 0) {
            <span class="badge failed">no check: it can only fail on an element it does not find</span>
          }
        </p>
      }
      <div class="row">
        <button type="button" (click)="startRun()" [disabled]="!!call.busy()">Run</button>
        <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> watch the browser</label>
        <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: [name()], suites: [] })">Export…</button>
        <button type="button" class="danger" (click)="remove()" [disabled]="!!call.busy()">Delete</button>
      </div>
      @if (call.busy(); as doing) {
        <p class="busy" role="status">{{ doing }}</p>
      }
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
    </section>

    @if (test(); as test) {
      <section class="panel stack plan">
        <h2>The plan</h2>
        @if (!test.hasPlan) {
          <p class="muted">{{ test.writtenByHand ? 'Written by hand: it has no plan.' : 'It has no plan: saved before plans were kept, or with a step JTests could not keep (the log says which). Build it again in the chat to have one.' }}</p>
        } @else if (test.editedByHand) {
          <p class="muted">Its file was edited by hand since it was saved: its plan no longer says what it does. Edit the file, or build the test again in the chat.</p>
        } @else {
          <ol class="plan-steps">
            <li class="login"><span class="number">1</span> Open the site <span class="muted">{{ plan()!.url }}</span></li>
            @if (plan()?.hasLogin) {
              <li class="login"><span class="number">{{ plan()!.loginStep }}</span> {{ plan()!.loginByHand ? 'Log in by hand' : 'Log in' }} <span class="muted">with the site's login</span></li>
            }
            @for (row of rows(); track row.from; let i = $index; let last = $last) {
              <li>
                <span class="number">{{ firstNumber() + i }}</span>
                <div class="grow stack-tight">
                  <input class="caption" [value]="row.caption" (input)="setCaption(i, value($event))" aria-label="What the step does" />
                  <code>{{ row.step.shown }}</code>
                  @if (row.step.expected; as expected) {
                    <label class="inline expected" [class.dropped]="!row.keepExpected">
                      <input type="checkbox" [checked]="row.keepExpected" (change)="keepExpected(i, $any($event.target).checked)" />
                      expected: {{ expected.caption }} <code>{{ expected.shown }}</code>
                    </label>
                  }
                </div>
                <button type="button" class="link" (click)="move(i, -1)" [disabled]="i === 0" title="Up">↑</button>
                <button type="button" class="link" (click)="move(i, 1)" [disabled]="last" title="Down">↓</button>
                <button type="button" class="link" (click)="removeStep(i)" title="Delete the step">✕</button>
              </li>
            }
          </ol>
          <div class="row">
            <button type="button" (click)="savePlan()" [disabled]="!!call.busy() || !changed()">Save the plan</button>
            <button type="button" class="secondary" (click)="loadPlan()" [disabled]="!!call.busy() || !changed()">Undo the changes</button>
            <span class="muted">Saving writes the test's file again from its plan. A step is added in the chat, where it is tried.</span>
          </div>
        }
      </section>
    }

    @if (source(); as source) {
      <section class="panel stack">
        <app-code-view [source]="source" [fileName]="name() + '.java'" />
        <p class="muted">The file JTests runs, in the workspace: change it there if you wish, it is compiled at each run; its plan then no longer describes it.</p>
      </section>
    }
  `,
  styles: `
    .plan,
    .plan + section {
      margin-top: 1rem;
    }
    .plan h2 {
      margin: 0;
    }
    .plan-steps {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }
    .plan-steps li {
      display: flex;
      gap: 0.6rem;
      align-items: flex-start;
      padding: 0.5rem 0.75rem;
      border: 1px solid var(--border);
      border-radius: 8px;
    }
    .number {
      font-weight: 600;
      min-width: 1.4rem;
    }
    .stack-tight {
      display: flex;
      flex-direction: column;
      gap: 0.3rem;
    }
    input.caption {
      width: 100%;
      box-sizing: border-box;
    }
    code {
      color: var(--muted);
      font-size: 0.82rem;
    }
    .expected.dropped {
      text-decoration: line-through;
      opacity: 0.6;
    }
  `,
})
export class TestDetail {
  readonly name = input.required<string>();
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly dialogs = inject(DialogsService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly source = signal('');
  protected readonly test = signal<SavedTest | undefined>(undefined);
  protected readonly watch = signal(false);
  protected readonly plan = signal<TestPlan | undefined>(undefined);
  protected readonly rows = signal<PlanRow[]>([]);
  protected readonly firstNumber = computed(() => this.plan()?.firstStepNumber ?? 1);
  /** Whether the plan shown differs from the one saved. */
  protected readonly changed = computed(() => {
    const plan = this.plan();
    if (!plan) return false;
    const rows = this.rows();
    return rows.length !== plan.steps.length
      || rows.some((row, i) => row.from !== i || row.caption !== row.step.caption || (!!row.step.expected && !row.keepExpected));
  });

  constructor() {
    this.dialogs.followChoice(() => ({ tests: [this.name()], suites: [] }));
    effect(() => {
      const site = this.selection.selectedId();
      const name = this.name();
      if (!site) return;
      this.call.send('Loading…', this.api.source(site, name), (answer) => this.source.set(answer.source));
      this.api.tests(site).subscribe((tests) => {
        const test = tests.find((one) => one.name === name);
        this.test.set(test);
        if (test?.demoable) this.loadPlan();
      });
    });
  }

  protected loadPlan(): void {
    this.api.testPlan(this.selection.selectedId(), this.name()).subscribe({
      next: (plan) => {
        this.plan.set(plan);
        this.rows.set(plan.steps.map((step, i) => ({ from: i, step, caption: step.caption, keepExpected: true })));
      },
      error: (error) => this.call.fail(error),
    });
  }

  protected setCaption(index: number, caption: string): void {
    this.rows.update((rows) => rows.map((row, i) => (i === index ? { ...row, caption } : row)));
  }

  protected keepExpected(index: number, keep: boolean): void {
    this.rows.update((rows) => rows.map((row, i) => (i === index ? { ...row, keepExpected: keep } : row)));
  }

  protected move(index: number, by: number): void {
    this.rows.update((rows) => {
      const moved = [...rows];
      [moved[index], moved[index + by]] = [moved[index + by], moved[index]];
      return moved;
    });
  }

  protected removeStep(index: number): void {
    this.rows.update((rows) => rows.filter((_, i) => i !== index));
  }

  protected savePlan(): void {
    const site = this.selection.selectedId();
    const edits = this.rows().map((row) => ({ from: row.from, caption: row.caption, expected: row.keepExpected && !!row.step.expected }));
    this.call.send('Saving the plan and compiling the test…', this.api.savePlan(site, this.name(), edits), (saved) => {
      this.test.set(saved);
      this.loadPlan();
      this.api.source(site, this.name()).subscribe((answer) => this.source.set(answer.source));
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
