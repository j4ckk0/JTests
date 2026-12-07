import { Component, DestroyRef, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, Run } from '../api.service';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The site's runs, the newest first — the one under way at the top, followed as it goes. */
@Component({
  selector: 'app-runs',
  imports: [RouterLink, LocalTime],
  template: `
    <h1>Runs @if (selection.site(); as site) { <span class="muted">of {{ site.name }}</span> }</h1>
    <section class="panel">
      @if (call.error(); as error) {
        <p class="error" role="alert">{{ error }}</p>
      }
      <table class="list">
        <thead>
          <tr><th>Run</th><th>What</th><th>Result</th><th>Started</th></tr>
        </thead>
        <tbody>
          @for (run of runs(); track run.id) {
            <tr>
              <td><a [routerLink]="['/runs', run.id]">{{ run.id }}</a></td>
              <td>{{ run.title }}</td>
              <td>
                <span class="badge {{ run.status }}">{{ run.status }}</span>
                <span class="muted">{{ run.passed }} passed · {{ run.failed }} failed{{ run.skipped ? ' · ' + run.skipped + ' skipped' : '' }}</span>
              </td>
              <td class="muted">{{ run.startedAt | localTime }}</td>
            </tr>
          } @empty {
            <tr><td colspan="4" class="muted">No run yet: run tests from <a routerLink="/tests">Tests</a> or <a routerLink="/suites">Suites</a>.</td></tr>
          }
        </tbody>
      </table>
    </section>
  `,
})
export class Runs {
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly runs = signal<Run[]>([]);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      if (site) this.load(site);
    });
    // a run under way: its line follows it
    const timer = setInterval(() => {
      if (this.runs().some((run) => run.status === 'running')) this.load(this.selection.selectedId());
    }, 2000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  private load(site: string): void {
    this.api.runs(site).subscribe({ next: (runs) => this.runs.set(runs), error: (error) => this.call.fail(error) });
  }
}
