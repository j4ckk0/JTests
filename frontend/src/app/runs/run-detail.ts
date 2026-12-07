import { Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, Run } from '../api.service';
import { CodeView } from '../shared/code-view';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * One run: each step's result as it comes, the failures' messages and traces, the screenshot of a page where a step
 * failed, the output, and its bug report to read or save; stopped while under way.
 */
@Component({
  selector: 'app-run-detail',
  imports: [RouterLink, LocalTime, CodeView],
  template: `
    <p><a routerLink="/runs">← Runs</a></p>
    @if (run(); as run) {
      <h1>{{ run.title }} <span class="badge {{ run.status }}">{{ run.status }}</span></h1>
      <section class="panel stack">
        <div class="row">
          <span>{{ run.passed }} passed · {{ run.failed }} failed{{ run.skipped ? ' · ' + run.skipped + ' skipped' : '' }}</span>
          <span class="muted">started {{ run.startedAt | localTime }}@if (run.endedAt) {, ended {{ run.endedAt | localTime: 'time' }}}</span>
          <span class="grow"></span>
          @if (run.status === 'running') {
            <span class="busy" role="status">{{ run.running ? 'Running ' + run.running + '…' : 'Starting…' }}</span>
            <button type="button" class="danger" (click)="cancel(run.id)">Stop</button>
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
            <tr><th>Step</th><th>Result</th><th>Time</th></tr>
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
                      <summary class="error">{{ result.message.split('\\n')[0] }}</summary>
                      <pre class="code">{{ result.trace ?? result.message }}</pre>
                    </details>
                  }
                </td>
                <td><span class="badge {{ result.status }}">{{ result.status === 'aborted' || result.status === 'skipped' ? 'not run' : result.status }}</span></td>
                <td class="muted">{{ (result.durationMs / 1000).toFixed(1) }} s</td>
              </tr>
            } @empty {
              <tr><td colspan="3" class="muted">{{ run.status === 'running' ? 'No test has ended yet.' : 'No test ran.' }}</td></tr>
            }
          </tbody>
        </table>
        @for (name of run.screenshots ?? []; track name) {
          <figure>
            <a [href]="screenshot(name)" [download]="name"><img [src]="screenshot(name)" [alt]="'The page when ' + name.replace('.png', '') + ' failed'" /></a>
            <figcaption class="muted">{{ name }}: the page when the step failed, as it was (what it shows is not scrubbed).</figcaption>
          </figure>
        }
        @if (run.output?.length) {
          <details>
            <summary>Output ({{ run.output!.length }} lines)</summary>
            <pre class="code">{{ run.output!.join('\\n') }}</pre>
          </details>
        }
      </section>
      @if (run.status !== 'running') {
        <section class="panel stack report">
          <div class="row">
            <h2>Bug report</h2>
            <span class="grow"></span>
            <button type="button" class="secondary" (click)="showReport(run.id)" [disabled]="!!call.busy()">{{ report() ? 'Again' : 'Write it' }}</button>
          </div>
          <p class="muted">
            Passed or not, the step that failed, what was expected and what happened, the steps to reproduce it, the
            stack trace, the site and the browser: in Markdown, to paste into a bug tracker. Save the screenshots beside it.
          </p>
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
  readonly id = input.required<string>();
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly run = signal<Run | undefined>(undefined);
  protected readonly report = signal<string | undefined>(undefined);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      if (site) this.load(site, this.id());
    });
    const timer = setInterval(() => {
      if (this.run()?.status === 'running') this.load(this.selection.selectedId(), this.id());
    }, 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected showReport(id: string): void {
    this.call.send('Writing the report…', this.api.runReport(this.selection.selectedId(), id), (text) => this.report.set(text));
  }

  protected screenshot(name: string): string {
    return this.api.screenshotUrl(this.selection.selectedId(), this.id(), name);
  }

  protected cancel(id: string): void {
    this.call.send('Stopping…', this.api.cancelRun(id), () => this.load(this.selection.selectedId(), id));
  }

  private load(site: string, id: string): void {
    this.api.run(site, id).subscribe({ next: (run) => this.run.set(run), error: (error) => this.call.fail(error) });
  }
}
