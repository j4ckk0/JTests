import { Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, SavedTest, Step, TestPlan } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { CallStatus } from '../shared/call-status';
import { CodeView } from '../shared/code-view';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { LocalTime } from '../shared/local-time';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { TestsState } from './tests-state';
import { TestVariants } from './test-variants';
import { OUTCOME } from '../shared/status-texts';

/** A step of the plan as the user edits it: which saved step it is, its explanation, whether it keeps its expected result. */
interface PlanRow {
  from: number;
  step: Step;
  caption: string;
  keepExpected: boolean;
}

/**
 * The test chosen in Tests' list (/tests/OrderTea): run it, open it in Build, export or delete it; the suites that run
 * it; its plan to edit — steps reordered, explained otherwise, deleted, an expected result dropped —, which writes its
 * file again; its variants, the monkey test ({@link TestVariants}); its Java source, what runs.
 */
@Component({
  selector: 'app-test-detail',
  imports: [RouterLink, CodeView, CallStatus, DeleteButton, LocalTime, TextPipe, TestVariants],
  template: `
    @if (!name()) {
      <p class="panel muted">{{ 'tests.chooseHint' | t }} <a routerLink="/build">{{ 'tests.buildLink' | t }}</a>.</p>
    } @else if (!test() && loaded()) {
      <p class="panel">{{ 'tests.noSuchTest' | t: name() }} <a routerLink="/tests">{{ 'tests.back' | t }}</a></p>
    } @else {
    <section class="panel stack">
      <div class="detail-head">
        <h2>{{ name() }}</h2>
        @if (test(); as test) {
          @if (test.lastStatus) {
            <span class="badge {{ test.lastStatus }}">{{ (OUTCOME[test.lastStatus] ?? test.lastStatus) | t }}</span>
            <span class="muted">{{ test.lastRunAt | localTime }}</span>
          } @else {
            <span class="badge">{{ 'tests.neverRun' | t }}</span>
          }
        }
      </div>
      @if (test(); as test) {
        <p class="request">
          {{ test.writtenByHand ? ('tests.byHandRequest' | t) : test.request }}
          @if (test.checks === 0) {
            <span class="badge failed">{{ 'tests.noCheck' | t }}</span>
          }
        </p>
      }
      <div class="detail-actions">
        <button type="button" (click)="startRun()" [disabled]="!!call.busy()">{{ 'tests.run' | t }}</button>
        <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> {{ 'tests.watchBrowser' | t }}</label>
        <button type="button" class="secondary" (click)="openInBuild()" [disabled]="!!call.busy()">{{ 'tests.openInBuild' | t }}</button>
        <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: [name()!], suites: [] })">{{ 'tests.export' | t }}</button>
        <app-delete-button [what]="'delete.test' | t: name()" [consequence]="'tests.deleteOne' | t" [disabled]="!!call.busy()" (confirmed)="remove()" />
      </div>
      <app-call-status [call]="call" />
      @if (inSuites().length) {
        <p class="muted">
          {{ 'tests.inSuites' | t }}
          @for (suite of inSuites(); track suite; let last = $last) {
            <a [routerLink]="['/suites', suite]">{{ suite }}</a>{{ last ? '.' : ',' }}
          }
        </p>
      }
    </section>

    @if (test(); as test) {
      <section class="panel stack plan">
        <h2>{{ 'tests.plan' | t }}</h2>
        @if (!test.hasPlan) {
          <p class="muted">{{ (test.writtenByHand ? 'tests.byHandNoPlan' : 'tests.noPlan') | t }}</p>
        } @else if (test.editedByHand) {
          <p class="muted">{{ 'tests.editedByHand' | t }}</p>
        } @else {
          <ol class="plan-steps">
            <li class="login"><span class="number">1</span> {{ 'tests.stepOpenSite' | t }} <span class="muted">{{ plan()!.url }}</span></li>
            @if (plan()?.hasLogin) {
              <li class="login"><span class="number">{{ plan()!.loginStep }}</span> {{ (plan()!.loginByHand ? 'tests.stepLoginByHand' : 'tests.stepLogin') | t }} <span class="muted">{{ 'tests.withLogin' | t }}</span></li>
            }
            @for (row of rows(); track row.from; let i = $index; let last = $last) {
              <li>
                <span class="number">{{ firstNumber() + i }}</span>
                <div class="grow stack-tight">
                  <input class="caption" [value]="row.caption" (input)="setCaption(i, value($event))" [attr.aria-label]="'tests.stepCaption' | t" />
                  <code>{{ row.step.shown }}</code>
                  @if (row.step.expected; as expected) {
                    <label class="inline expected" [class.dropped]="!row.keepExpected">
                      <input type="checkbox" [checked]="row.keepExpected" (change)="keepExpected(i, $any($event.target).checked)" />
                      {{ 'tests.expected' | t: expected.caption }} <code>{{ expected.shown }}</code>
                    </label>
                  }
                </div>
                <button type="button" class="link" (click)="move(i, -1)" [disabled]="i === 0" [title]="'tests.up' | t">↑</button>
                <button type="button" class="link" (click)="move(i, 1)" [disabled]="last" [title]="'tests.down' | t">↓</button>
                <button type="button" class="link" (click)="removeStep(i)" [title]="'tests.deleteStep' | t">✕</button>
              </li>
            }
          </ol>
          <div class="row">
            <button type="button" (click)="savePlan()" [disabled]="!!call.busy() || !changed()">{{ 'tests.savePlan' | t }}</button>
            <button type="button" class="secondary" (click)="loadPlan()" [disabled]="!!call.busy() || !changed()">{{ 'tests.undoChanges' | t }}</button>
            <span class="muted">{{ 'tests.saveHint' | t }}</span>
          </div>
        }
      </section>
    }

    @if (test()?.demoable) {
      <app-test-variants [site]="siteId()" [test]="name()!" (keptTest)="state.load(siteId())" />
    }

    @if (source(); as source) {
      <details class="panel">
        <summary>{{ 'tests.javaClass' | t }}</summary>
        <app-code-view [source]="source" [fileName]="name() + '.java'" />
        <p class="muted">{{ 'tests.javaNote' | t }}</p>
      </details>
    }
    }
  `,
  styles: `
    .plan,
    details.panel {
      margin-top: 1rem;
    }
    .request {
      margin: 0;
    }
    summary {
      cursor: pointer;
      color: var(--muted);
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
  /** The test's name, as the route gives it; none, nothing chosen. */
  readonly name = input<string>();
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly dialogs = inject(DialogsService);
  private readonly draft = inject(BuildDraftService);
  protected readonly state = inject(TestsState);
  protected readonly call = new ViewCall();
  protected readonly siteId = computed(() => this.selection.selectedId());
  protected readonly value = valueOf;
  protected readonly OUTCOME = OUTCOME;
  protected readonly source = signal('');
  protected readonly test = signal<SavedTest | undefined>(undefined);
  /** The site's tests have been read: a test not among them is not the site's. */
  protected readonly loaded = signal(false);
  /** The suites that run it, by name. */
  protected readonly inSuites = computed(() => this.test()?.suites ?? []);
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
    // the test shown, which File ▸ Export tests… starts with when no test is checked in the list
    effect(() => this.state.shown.set(this.name()));
    inject(DestroyRef).onDestroy(() => this.state.shown.set(undefined));
    effect(() => {
      const site = this.selection.selectedId();
      const name = this.name();
      if (!site || !name) return;
      // another test: nothing of the one before — its message, its answers still on their way
      untracked(() => {
        this.test.set(undefined);
        this.loaded.set(false);
        this.source.set('');
        this.plan.set(undefined);
        this.call.error.set(undefined);
        const still = () => this.name() === name;
        this.api.source(site, name).subscribe({ next: (answer) => still() && this.source.set(answer.source), error: () => this.source.set('') });
        this.api.tests(site).subscribe((tests) => {
          if (!still()) return;
          const test = tests.find((one) => one.name === name);
          this.test.set(test);
          this.loaded.set(true);
          if (test?.demoable) this.loadPlan();
        });
      });
    });
  }

  /** Build, working on this test: its list of actions, the chat to add some. */
  protected openInBuild(): void {
    const name = this.name()!;
    this.call.send('tests.openingInBuild', this.api.chooseTest(this.selection.selectedId(), this.test()?.demoable ? name : ''), () => {
      this.draft.chosen.set(name);
      void this.router.navigate(['/build']);
    });
  }

  protected loadPlan(): void {
    this.api.testPlan(this.selection.selectedId(), this.name()!).subscribe({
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
    this.call.send('tests.savingPlan', this.api.savePlan(site, this.name()!, edits), (saved) => {
      this.test.set(saved);
      this.loadPlan();
      this.api.source(site, this.name()!).subscribe((answer) => this.source.set(answer.source));
      this.state.load(site);
    });
  }

  protected startRun(): void {
    this.call.send('tests.starting', this.api.startRun(this.selection.selectedId(), [this.name()!], '', this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected remove(): void {
    this.call.send('common.deleting', this.api.deleteTest(this.selection.selectedId(), this.name()!), () => {
      this.state.load(this.selection.selectedId());
      void this.router.navigate(['/tests']);
    });
  }
}
