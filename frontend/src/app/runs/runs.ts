import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe, TextsService } from '@jtools/web';
import { ApiService, Run } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CheckAll, CheckedItems, showsOneOf, ticked } from '../shared/checked-items';
import { DeleteButton } from '../shared/delete-button';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { LocalTime } from '../shared/local-time';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { RUN_STATUS } from '../shared/status-texts';
import { readEveryWhile } from '../shared/poll';

/** The site's runs, as Runs' list and the run shown beside it both read them: a run deleted there goes from the list. */
@Injectable()
export class RunsState {
  private readonly api = inject(ApiService);
  readonly runs = signal<Run[]>([]);
  readonly call = new ViewCall();

  load(site: string): void {
    this.api.runs(site).subscribe({ next: (runs) => this.runs.set(runs), error: (error) => this.call.fail(error) });
  }
}

/**
 * The site's runs, newest first: the list — what ran, how it went, when —, and beside it the run chosen (its own
 * route, /runs/<id>). A run starts from Run in Tests, a test, or a suite; one under way is followed in the list. Some
 * checked in the list: delete them — a run under way has no box until it ends.
 */
@Component({
  selector: 'app-runs',
  providers: [RunsState],
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CallStatus, CheckAll, DeleteButton, ListDetail, ListPanel, LocalTime, TextPipe, TextCountPipe],
  template: `
    <h1>{{ 'runs.title' | t }} @if (selection.site(); as site) { <span class="muted">{{ 'runs.ofSite' | t: site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">{{ 'runs.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list [title]="'runs.title' | t" [filterLabel]="'runs.filter' | t" [filterable]="state.runs().length > 8" [(filter)]="filter">
          <app-check-all [items]="checks" />
          <ul class="items">
            @for (run of filtered(); track run.id) {
              <li class="checkable">
                <input type="checkbox" [attr.aria-label]="'list.choose' | t: run.title" [checked]="checks.has(run.id)"
                       (change)="checks.check(run.id, ticked($event))" [style.visibility]="run.status === 'running' ? 'hidden' : null"
                       [disabled]="run.status === 'running'" />
                <a class="item" [routerLink]="['/runs', run.id]" routerLinkActive="chosen">
                  <span class="item-name">{{ run.title }}</span>
                  <span class="item-what">{{ run.startedAt | localTime }} · {{ 'runs.passed' | tn: run.passed }} · {{ 'runs.failed' | tn: run.failed }}{{ run.skipped ? ' · ' + ('runs.notRun' | tn: run.skipped) : '' }}</span>
                  <span class="badge {{ run.status }}">{{ status[run.status] | t }}</span>
                </a>
              </li>
            } @empty {
              <li class="empty">
                @if (state.runs().length) {
                  {{ 'runs.noMatch' | t }}
                } @else {
                  {{ 'runs.none' | t }} <a routerLink="/tests">{{ 'nav.tests' | t }}</a> {{ 'runs.or' | t }} <a routerLink="/suites">{{ 'nav.suites' | t }}</a>{{ 'runs.noneEnd' | t }}
                }
              </li>
            }
          </ul>
          @if (checks.count(); as count) {
            <div class="bulk stack-tight" [attr.aria-label]="'runs.chosenLabel' | t">
              <strong>{{ 'runs.chosen' | tn: count }}</strong>
              <div class="row">
                <app-delete-button [what]="count === 1 ? ('delete.run' | t: titleOf(checks.keys()[0])) : ('runs.deleteMany' | tn: count)"
                                   [consequence]="(count === 1 ? 'runs.deleteConsequence' : 'runs.deleteManyConsequence') | t"
                                   [disabled]="!!call.busy()" (confirmed)="deleteChosen()" />
              </div>
            </div>
          }
          <app-call-status [call]="call" />
          @if (call.error() ?? state.call.error(); as error) {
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
  protected readonly state = inject(RunsState);
  protected readonly filter = signal('');
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.state.runs().filter((run) => !words || (run.title + ' ' + run.status + ' ' + this.texts.t(RUN_STATUS[run.status])).toLowerCase().includes(words));
  });
  protected readonly checks = new CheckedItems(computed(() => this.filtered().filter((run) => run.status !== 'running').map((run) => run.id)));
  protected readonly ticked = ticked;

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        this.checks.clear();
        if (site) this.state.load(site);
        // the site changed after the first one: the run shown belongs to the other site
        if (before && site !== before) void this.router.navigate(['/runs']);
        before = site;
      });
    });
    // a run under way: its line follows it
    readEveryWhile(() => this.state.runs().some((run) => run.status === 'running'), () => this.state.load(this.selection.selectedId()), 2000);
  }

  protected titleOf(id: string): string {
    return this.state.runs().find((run) => run.id === id)?.title ?? id;
  }

  protected deleteChosen(): void {
    const site = this.selection.selectedId();
    this.checks.deleteChecked(this.call, (id) => this.api.deleteRun(site, id), (deleted) => {
      this.state.load(site);
      if (showsOneOf(this.router, deleted.map((name) => ['/runs', name]))) void this.router.navigate(['/runs']);
    });
  }
}
