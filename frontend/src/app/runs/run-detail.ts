import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, Run } from '../api.service';
import { CodeView } from '../shared/code-view';
import { DeleteButton } from '../shared/delete-button';
import { LocalTime } from '../shared/local-time';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { RESULT_STATUS, RUN_STATUS } from '../shared/status-texts';
import { readEveryWhile } from '../shared/poll';
import { RunsState } from './runs';

/**
 * One run: each step's result as it comes, the failures' messages and traces, the screenshot of a page where a step
 * failed, the output, and its bug report to read or save; stopped while under way, deleted once ended.
 */
@Component({
  selector: 'app-run-detail',
  imports: [RouterLink, LocalTime, CodeView, DeleteButton, TextPipe, TextCountPipe],
  template: `
    @if (!id()) {
      <p class="panel muted">{{ 'runs.choose' | t }}</p>
    } @else if (run(); as run) {
      <section class="panel stack">
        <div class="detail-head">
          <h2>{{ run.title }}</h2>
          <span class="badge {{ run.status }}">{{ status[run.status] | t }}</span>
          <span class="muted">{{ run.endedAt ? ('runs.startedEnded' | t: (run.startedAt | localTime) : (run.endedAt | localTime: 'time')) : ('runs.started' | t: (run.startedAt | localTime)) }}</span>
        </div>
        <div class="detail-actions">
          <span>{{ 'runs.passed' | tn: run.passed }} · {{ 'runs.failed' | tn: run.failed }}{{ run.skipped ? ' · ' + ('runs.notRun' | tn: run.skipped) : '' }}</span>
          @if (run.status === 'running') {
            <span class="busy" role="status">{{ run.running ? ('runs.running' | t: run.running) : ('runs.starting' | t) }}</span>
            <button type="button" class="danger stop" (click)="cancel(run.id)">{{ 'runs.stop' | t }}</button>
          } @else {
            <span class="grow"></span>
            <app-delete-button [what]="'delete.run' | t: run.title" [consequence]="'runs.deleteConsequence' | t"
                               [disabled]="!!call.busy()" (confirmed)="remove(run.id)" />
          }
        </div>
        @if (run.error) {
          <pre class="code error">{{ run.error }}</pre>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        <table class="list">
          <thead>
            <tr><th>{{ 'runs.step' | t }}</th><th>{{ 'runs.result' | t }}</th><th>{{ 'runs.time' | t }}</th></tr>
          </thead>
          <tbody>
            @for (result of run.results ?? []; track $index) {
              <tr>
                <td>
                  @if (result.step) {
                    <strong>{{ result.displayName }}</strong>
                    <div class="muted"><a [routerLink]="['/tests', result.testClass]">{{ result.testClass }}</a></div>
                  } @else {
                    <a [routerLink]="['/tests', result.testClass]">{{ result.testClass }}</a>
                    <div class="muted">{{ result.displayName }}</div>
                  }
                  @if (result.message) {
                    <details>
                      <summary class="error">{{ result.summary }}</summary>
                      <pre class="code">{{ result.trace ?? result.message }}</pre>
                    </details>
                  }
                </td>
                <td><span class="badge {{ result.status }}">{{ resultStatus[result.status] ? (resultStatus[result.status] | t) : result.status }}</span></td>
                <td class="muted">{{ (result.durationMs / 1000).toFixed(1) }} s</td>
              </tr>
            } @empty {
              <tr><td colspan="3" class="muted">{{ (run.status === 'running' ? 'runs.noneEnded' : 'runs.noneRan') | t }}</td></tr>
            }
          </tbody>
        </table>
        @for (name of run.screenshots ?? []; track name) {
          <figure>
            <a [href]="screenshot(name)" [download]="name"><img [src]="screenshot(name)" [alt]="'runs.screenshotAlt' | t: name.replace('.png', '')" /></a>
            <figcaption class="muted">{{ 'runs.screenshotCaption' | t: name }}</figcaption>
          </figure>
        }
        @if (run.output?.length) {
          <details>
            <summary>{{ 'runs.output' | tn: run.output!.length }}</summary>
            <pre class="code">{{ run.output!.join('\\n') }}</pre>
          </details>
        }
      </section>
      @if (run.status !== 'running') {
        <section class="panel stack report">
          <div class="row">
            <h2>{{ 'runs.report' | t }}</h2>
            <span class="grow"></span>
            <button type="button" class="secondary" (click)="showReport(run.id)" [disabled]="!!call.busy()">{{ (report() ? 'runs.reportAgain' : 'runs.reportWrite') | t }}</button>
          </div>
          <p class="muted">{{ 'runs.reportHint' | t }}</p>
          @if (report(); as text) {
            <app-code-view [source]="text" [fileName]="run.id + '-report.md'" />
          }
        </section>
      }
    } @else if (call.error(); as error) {
      <p class="error" role="alert">{{ error }}</p>
    }
  `,
  styles: `
    summary {
      cursor: pointer;
    }
    .stop {
      margin-left: auto;
    }
    figure {
      margin: 0;
    }
    figure img {
      max-width: 100%;
      border: 1px solid var(--border);
      border-radius: 6px;
    }
    .report {
      margin-top: 1rem;
    }
    .report h2 {
      margin: 0;
    }
  `,
})
export class RunDetail {
  /** The run's id, as the route gives it; none, nothing chosen. */
  readonly id = input<string>();
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly runs = inject(RunsState);
  protected readonly call = new ViewCall();
  protected readonly status = RUN_STATUS;
  protected readonly resultStatus = RESULT_STATUS;
  protected readonly run = signal<Run | undefined>(undefined);
  protected readonly report = signal<string | undefined>(undefined);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      const id = this.id();
      // another run: nothing of the one before — its message, its report
      untracked(() => {
        this.run.set(undefined);
        this.report.set(undefined);
        this.call.error.set(undefined);
        if (site && id) this.load(site, id);
      });
    });
    readEveryWhile(() => this.run()?.status === 'running', () => this.load(this.selection.selectedId(), this.id()!), 1000);
  }

  protected showReport(id: string): void {
    this.call.send('runs.writingReport', this.api.runReport(this.selection.selectedId(), id), (text) => this.report.set(text));
  }

  protected screenshot(name: string): string {
    return this.api.screenshotUrl(this.selection.selectedId(), this.id()!, name);
  }

  protected remove(id: string): void {
    const site = this.selection.selectedId();
    this.call.send('common.deleting', this.api.deleteRun(site, id), () => {
      this.runs.load(site);
      void this.router.navigate(['/runs']);
    });
  }

  protected cancel(id: string): void {
    this.call.send('runs.stopping', this.api.cancelRun(id), () => this.load(this.selection.selectedId(), id));
  }

  private load(site: string, id: string): void {
    this.api.run(site, id).subscribe({
      // an answer for the run shown only: a poll of the run before may still come
      next: (run) => {
        if (this.id() !== id) return;
        this.run.set(run);
        this.call.error.set(undefined);
      },
      error: (error) => {
        if (this.id() === id) this.call.fail(error);
      },
    });
  }
}
