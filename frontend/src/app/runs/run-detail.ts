import { Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, Run } from '../api.service';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { WorkspaceService } from '../workspace.service';

/** One run: each test's result as it comes, the failures' messages and traces, the output; stopped while under way. */
@Component({
  selector: 'app-run-detail',
  imports: [RouterLink, LocalTime],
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
            <tr><th>Test</th><th>Result</th><th>Time</th></tr>
          </thead>
          <tbody>
            @for (result of run.results ?? []; track $index) {
              <tr>
                <td>
                  <a [routerLink]="['/tests', result.testClass]">{{ result.testClass }}</a>
                  <div class="muted">{{ result.displayName }}</div>
                  @if (result.message) {
                    <details>
                      <summary class="error">{{ result.message.split('\\n')[0] }}</summary>
                      <pre class="code">{{ result.trace ?? result.message }}</pre>
                    </details>
                  }
                </td>
                <td><span class="badge {{ result.status }}">{{ result.status }}</span></td>
                <td class="muted">{{ (result.durationMs / 1000).toFixed(1) }} s</td>
              </tr>
            } @empty {
              <tr><td colspan="3" class="muted">{{ run.status === 'running' ? 'No test has ended yet.' : 'No test ran.' }}</td></tr>
            }
          </tbody>
        </table>
        @if (run.output?.length) {
          <details>
            <summary>Output ({{ run.output!.length }} lines)</summary>
            <pre class="code">{{ run.output!.join('\\n') }}</pre>
          </details>
        }
      </section>
    } @else if (call.error(); as error) {
      <p class="error" role="alert">{{ error }}</p>
    }
  `,
  styles: `
    .grow {
      flex: 1;
    }
    summary {
      cursor: pointer;
    }
  `,
})
export class RunDetail {
  readonly id = input.required<string>();
  private readonly workspace = inject(WorkspaceService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly run = signal<Run | undefined>(undefined);

  constructor() {
    effect(() => {
      const site = this.workspace.selectedId();
      if (site) this.load(site, this.id());
    });
    const timer = setInterval(() => {
      if (this.run()?.status === 'running') this.load(this.workspace.selectedId(), this.id());
    }, 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected cancel(id: string): void {
    this.call.run('Stopping…', this.api.cancelRun(id), () => this.load(this.workspace.selectedId(), id));
  }

  private load(site: string, id: string): void {
    this.api.run(site, id).subscribe({ next: (run) => this.run.set(run), error: (error) => this.call.fail(error) });
  }
}
