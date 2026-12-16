import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe, TextsService } from '@jtools/web';
import { ApiService, Run, RunStatus } from '../api.service';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { LocalTime } from '../shared/local-time';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A run's status as the page shows it: the server's code, each with its text's key. */
export const RUN_STATUS: Record<RunStatus, string> = {
  running: 'runs.status.running',
  passed: 'runs.status.passed',
  failed: 'runs.status.failed',
  cancelled: 'runs.status.cancelled',
  skipped: 'runs.status.skipped',
  error: 'runs.status.error',
};

/**
 * The site's runs, newest first: the list — what ran, how it went, when —, and beside it the run chosen (its own
 * route, /runs/<id>). A run starts from Run in Tests, a test, or a suite; one under way is followed in the list.
 */
@Component({
  selector: 'app-runs',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ListDetail, ListPanel, LocalTime, TextPipe, TextCountPipe],
  template: `
    <h1>{{ 'runs.title' | t }} @if (selection.site(); as site) { <span class="muted">{{ 'runs.ofSite' | t: site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">{{ 'runs.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list [title]="'runs.title' | t" [filterLabel]="'runs.filter' | t" [filterable]="runs().length > 8" [(filter)]="filter">
          <ul class="items">
            @for (run of filtered(); track run.id) {
              <li>
                <a class="item" [routerLink]="['/runs', run.id]" routerLinkActive="chosen">
                  <span class="item-name">{{ run.title }}</span>
                  <span class="item-what">{{ run.startedAt | localTime }} · {{ 'runs.passed' | tn: run.passed }} · {{ 'runs.failed' | tn: run.failed }}{{ run.skipped ? ' · ' + ('runs.notRun' | tn: run.skipped) : '' }}</span>
                  <span class="badge {{ run.status }}">{{ status[run.status] | t }}</span>
                </a>
              </li>
            } @empty {
              <li class="empty">
                @if (runs().length) {
                  {{ 'runs.noMatch' | t }}
                } @else {
                  {{ 'runs.none' | t }} <a routerLink="/tests">{{ 'nav.tests' | t }}</a> {{ 'runs.or' | t }} <a routerLink="/suites">{{ 'nav.suites' | t }}</a>{{ 'runs.noneEnd' | t }}
                }
              </li>
            }
          </ul>
          @if (call.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
        </app-list-panel>
        <div detail><router-outlet /></div>
      </app-list-detail>
    }
  `,
})
export class Runs {
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly texts = inject(TextsService);
  protected readonly call = new ViewCall();
  protected readonly status = RUN_STATUS;
  protected readonly runs = signal<Run[]>([]);
  protected readonly filter = signal('');
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.runs().filter((run) => !words || (run.title + ' ' + run.status + ' ' + this.texts.t(RUN_STATUS[run.status])).toLowerCase().includes(words));
  });

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        if (site) this.load(site);
        // the site changed after the first one: the run shown belongs to the other site
        if (before && site !== before) void this.router.navigate(['/runs']);
        before = site;
      });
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
