import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, SavedTest, TestSuite } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The site's suites and tests, as Suites' list and the suite shown beside it both read them. */
@Injectable()
export class SuitesState {
  private readonly api = inject(ApiService);
  readonly suites = signal<TestSuite[]>([]);
  readonly tests = signal<SavedTest[]>([]);
  /** The site's suites have been read: a suite not among them is not the site's. */
  readonly loaded = signal(false);
  readonly call = new ViewCall();

  load(site: string): void {
    this.api.suites(site).subscribe({
      next: (suites) => {
        this.suites.set(suites);
        this.loaded.set(true);
      },
      error: (error) => this.call.fail(error),
    });
    this.api.tests(site).subscribe((tests) => this.tests.set(tests));
  }
}

/**
 * The site's suites, each a JUnit suite of its tests in their order: the list, + New suite, and beside it the suite
 * chosen (its own route, /suites/Smoke), which the list outlives — its filter stays as another is chosen.
 */
@Component({
  selector: 'app-suites',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ListDetail, ListPanel, TextPipe, TextCountPipe],
  providers: [SuitesState],
  template: `
    <h1>{{ 'suites.title' | t }} @if (selection.site(); as site) { <span class="muted">{{ 'suites.ofSite' | t: site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">{{ 'suites.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list [title]="'suites.title' | t" [newLabel]="'suites.new' | t" [filterLabel]="'suites.filter' | t" [filterable]="state.suites().length > 8" [(filter)]="filter"
                        (create)="create()">
          <ul class="items">
            @for (suite of shown(); track suite.name) {
              <li>
                <a class="item" [routerLink]="['/suites', suite.name]" routerLinkActive="chosen">
                  <span class="item-name">{{ suite.name }}</span>
                  <span class="item-what">{{ suite.title }} · {{ 'suites.tests' | tn: suite.tests.length }}</span>
                </a>
              </li>
            } @empty {
              <li class="empty">{{ (state.suites().length ? 'suites.noMatch' : 'suites.none') | t }}</li>
            }
          </ul>
          <a class="from-document" routerLink="/suites/document" routerLinkActive="chosen">{{ 'documents.open' | t }}</a>
          @if (state.call.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
        </app-list-panel>
        <div detail><router-outlet /></div>
      </app-list-detail>
    }
  `,
})
export class Suites {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly state = inject(SuitesState);
  private readonly dialogs = inject(DialogsService);
  private readonly router = inject(Router);
  protected readonly filter = signal('');
  protected readonly shown = computed(() => {
    const words = this.filter().toLowerCase();
    return this.state.suites().filter((suite) => !words || (suite.name + ' ' + suite.title).toLowerCase().includes(words));
  });

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        if (site) this.state.load(site);
        // the site changed after the first one: the suite shown belongs to the other site
        if (before && site !== before) void this.router.navigate(['/suites']);
        before = site;
      });
    });
    // tests and suites imported from a JTests file while the view is shown: read again
    let imports = this.dialogs.imported();
    effect(() => {
      const now = this.dialogs.imported();
      if (now === imports) return;
      imports = now;
      untracked(() => this.state.load(this.selection.selectedId()));
    });
  }

  protected create(): void {
    void this.router.navigate(['/suites', 'new']);
  }
}
