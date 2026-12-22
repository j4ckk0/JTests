import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { tap } from 'rxjs';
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
 * One run: each step's result as it comes; under a failed step, what it left — what was expected and what happened,
 * the page then, its screenshot, its trace for Playwright's Trace Viewer, what the browser told, the Java stack
 * trace —; the output, and its bug report to read or save; stopped while under way, deleted once ended.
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
                  @if (!result.evidence && result.message) {
                    <details>
                      <summary class="error">{{ result.summary }}</summary>
                      <pre class="code">{{ result.trace ?? result.message }}</pre>
                    </details>
                  }
                </td>
                <td><span class="badge {{ result.status }}">{{ resultStatus[result.status] ? (resultStatus[result.status] | t) : result.status }}</span></td>
                <td class="muted">{{ (result.durationMs / 1000).toFixed(1) }} s</td>
              </tr>
              @if (result.evidence; as evidence) {
                <tr class="evidence-row">
                  <td colspan="3">
                    <section class="evidence stack" [attr.aria-label]="'runs.evidence' | t">
                      <dl class="facts">
                        @if (evidence.expected) {
                          <dt>{{ 'runs.expected' | t }}</dt>
                          <dd>{{ evidence.expected }}</dd>
                        }
                        <dt>{{ 'runs.happened' | t }}</dt>
                        <dd class="error">{{ result.summary }}</dd>
                        @if (result.waitingFor) {
                          <dt>{{ 'runs.waitingFor' | t }}</dt>
                          <dd><code>{{ result.waitingFor }}</code></dd>
                        }
                        @if (evidence.pageUrl) {
                          <dt>{{ 'runs.pageThen' | t }}</dt>
                          <dd>{{ evidence.pageTitle || ('runs.untitled' | t) }} · <code>{{ evidence.pageUrl }}</code></dd>
                        }
                      </dl>
                      @if (evidence.screenshot; as name) {
                        <figure>
                          <a [href]="screenshot(name)" [download]="name"><img [src]="screenshot(name)" [alt]="'runs.screenshotAlt' | t: name.replace('.png', '')" /></a>
                          <figcaption class="muted">{{ 'runs.screenshotCaption' | t: name }}</figcaption>
                        </figure>
                      }
                      @if (evidence.recording === 'pending') {
                        <p class="muted">{{ 'runs.evidencePending' | t }}</p>
                      } @else if (evidence.recording === 'none') {
                        <p class="muted">{{ 'runs.evidenceNone' | t }}</p>
                      } @else if (evidence.trace) {
                        <div class="row">
                          <button type="button" class="secondary" (click)="showTrace(result.testClass)" [disabled]="!!call.busy()">{{ 'runs.showTrace' | t }}</button>
                          <a class="button secondary" [href]="traceUrl(result.testClass)" [download]="result.testClass + '-trace.zip'">{{ 'runs.downloadTrace' | t }}</a>
                        </div>
                        <p class="muted">{{ 'runs.traceHint' | t }}</p>
                      } @else {
                        <p class="muted">{{ 'runs.noTrace' | t }}</p>
                      }
                      @if (evidence.recording === 'kept') {
                        @if (evidence.told.length) {
                          <details>
                            <summary>{{ 'runs.told' | tn: evidence.told.length }}</summary>
                            <table class="list told">
                              <tbody>
                                @for (line of evidence.told; track $index) {
                                  <tr>
                                    <td class="muted">{{ 'runs.toldStep' | t: line.step }}</td>
                                    <td><code>{{ line.kind }}</code></td>
                                    <td><pre class="code">{{ line.text }}</pre></td>
                                  </tr>
                                }
                              </tbody>
                            </table>
                          </details>
                        } @else {
                          <p class="muted">{{ 'runs.toldNothing' | t }}</p>
                        }
                      }
                      <details>
                        <summary>{{ 'runs.javaTrace' | t }}</summary>
                        <pre class="code">{{ result.trace ?? result.message }}</pre>
                      </details>
                    </section>
                  </td>
                </tr>
              }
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
    .evidence-row td {
      border-top: none;
    }
    .evidence {
      padding: 0.75rem;
      border: 1px solid var(--border);
      border-radius: 6px;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 0.25rem 1rem;
      margin: 0;
    }
    .facts dt {
      font-weight: 600;
    }
    .facts dd {
      margin: 0;
      overflow-wrap: anywhere;
    }
    .told pre {
      margin: 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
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
    // read again while the run is under way, or while a failure's trace is still being scrubbed: a stopped run's comes after its end
    readEveryWhile(
      () => this.run()?.status === 'running' || !!this.run()?.results?.some((result) => result.evidence?.recording === 'pending'),
      () => this.load(this.selection.selectedId(), this.id()!),
      1000,
    );
  }

  protected showReport(id: string): void {
    this.call.send('runs.writingReport', this.api.runReport(this.selection.selectedId(), id), (text) => this.report.set(text));
  }

  protected screenshot(name: string): string {
    return this.api.screenshotUrl(this.selection.selectedId(), this.id()!, name);
  }

  protected traceUrl(test: string): string {
    return this.api.traceUrl(this.selection.selectedId(), this.id()!, test);
  }

  /** The trace in Playwright's Trace Viewer, in a tab of its own: opened at the click, so that no blocker stops it. */
  protected showTrace(test: string): void {
    const tab = window.open('', '_blank');
    // a refusal leaves no empty tab behind
    const shown = this.api.showTrace(this.selection.selectedId(), this.id()!, test).pipe(tap({ error: () => tab?.close() }));
    this.call.send('runs.showingTrace', shown, ({ url }) => {
      if (!tab) return;
      tab.opener = null;
      tab.location.href = url;
    });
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
