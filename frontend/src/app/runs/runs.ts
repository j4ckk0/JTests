import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { ApiService, Run } from '../api.service';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { LocalTime } from '../shared/local-time';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The site's runs, newest first: the list — what ran, how it went, when —, and beside it the run chosen (its own
 * route, /runs/<id>). A run starts from Run in Tests, a test, or a suite; one under way is followed in the list.
 */
@Component({
  selector: 'app-runs',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ListDetail, ListPanel, LocalTime],
  template: `
    <h1>Runs @if (selection.site(); as site) { <span class="muted">of {{ site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">Add the site to test first, in <a routerLink="/sites">Sites</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list title="Runs" [filterable]="runs().length > 8" [(filter)]="filter">
          <ul class="items">
            @for (run of shown(); track run.id) {
              <li>
                <a class="item" [routerLink]="['/runs', run.id]" routerLinkActive="chosen">
                  <span class="item-name">{{ run.title }}</span>
                  <span class="item-what">{{ run.startedAt | localTime }} · {{ run.passed }} passed · {{ run.failed }} failed{{ run.skipped ? ' · ' + run.skipped + ' not run' : '' }}</span>
                  <span class="badge {{ run.status }}">{{ run.status }}</span>
                </a>
              </li>
            } @empty {
              <li class="empty">
                @if (runs().length) {
                  No run matches the filter.
                } @else {
                  No run yet: Run, in <a routerLink="/tests">Tests</a> or <a routerLink="/suites">Suites</a>, starts one.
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
  protected readonly call = new ViewCall();
  protected readonly runs = signal<Run[]>([]);
  protected readonly filter = signal('');
  protected readonly shown = computed(() => {
    const words = this.filter().toLowerCase();
    return this.runs().filter((run) => !words || (run.title + ' ' + run.status).toLowerCase().includes(words));
  });

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        if (site) this.load(site);
        // another site chosen — not the first one answered as the page opens: the run shown was the other site's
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

  /** Reads the list again: a run just started from another view is the newest. */
  load(site: string): void {
    this.api.runs(site).subscribe({ next: (runs) => this.runs.set(runs), error: (error) => this.call.fail(error) });
  }
}
