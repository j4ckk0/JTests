import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { TestsState } from './tests-state';
import { OUTCOME } from '../shared/status-texts';

/**
 * The site's tests: the list — each test's request and last result —, + New test (built in Build), and beside it
 * the test chosen (its own route, /tests/OrderTea). Some checked in the list: run them, make a suite of them, export
 * them, delete them. The list outlives the choice: its filter and the tests checked stay.
 */
@Component({
  selector: 'app-tests',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CallStatus, DeleteButton, ListDetail, ListPanel, TextPipe, TextCountPipe],
  providers: [TestsState],
  template: `
    <h1>{{ 'tests.title' | t }} @if (selection.site(); as site) { <span class="muted">{{ 'tests.ofSite' | t: site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">{{ 'tests.addSiteFirst' | t }} <a routerLink="/sites">{{ 'tests.sitesLink' | t }}</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list [title]="'tests.title' | t" [newLabel]="'tests.new' | t" [filterLabel]="'tests.filter' | t" [filterable]="state.tests().length > 8" [(filter)]="filter"
                        (create)="newTest()">
          @if (filtered().length > 1) {
            <label class="inline all">
              <input type="checkbox" [checked]="allChecked()" (change)="checkAll(ticked($event))" [attr.aria-label]="'tests.chooseAll' | t" /> {{ 'tests.all' | t }}
            </label>
          }
          <ul class="items">
            @for (test of filtered(); track test.name) {
              <li class="checkable">
                <input type="checkbox" [attr.aria-label]="'tests.choose' | t: test.name" [checked]="checked().includes(test.name)"
                       (change)="check(test.name, ticked($event))" />
                <a class="item" [routerLink]="['/tests', test.name]" routerLinkActive="chosen">
                  <span class="item-name">{{ test.name }}</span>
                  <span class="item-what">{{ test.writtenByHand ? ('tests.byHand' | t) : test.request }}</span>
                  <span class="badge {{ test.lastStatus }}">{{ test.lastStatus ? ((OUTCOME[test.lastStatus] ?? test.lastStatus) | t) : ('tests.neverRun' | t) }}</span>
                </a>
              </li>
            } @empty {
              <li class="empty">{{ (state.tests().length ? 'tests.noMatch' : 'tests.none') | t }}</li>
            }
          </ul>
          @if (checked().length; as count) {
            <div class="bulk stack-tight" [attr.aria-label]="'tests.chosenLabel' | t">
              <strong>{{ 'tests.chosen' | tn: count }}</strong>
              <div class="row">
                <button type="button" (click)="runChosen()" [disabled]="!!call.busy()">{{ 'tests.runCount' | tn: count }}</button>
                <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set(ticked($event))" /> {{ 'tests.watch' | t }}</label>
              </div>
              <div class="row">
                <button type="button" class="secondary" (click)="makeSuite()">{{ 'tests.makeSuite' | t }}</button>
                <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: checked(), suites: [] })">{{ 'tests.export' | t }}</button>
                <app-delete-button [what]="count === 1 ? ('delete.test' | t: checked()[0]) : ('tests.deleteMany' | tn: count)"
                                   [consequence]="(count === 1 ? 'tests.deleteOne' : 'tests.deleteManyConsequence') | t"
                                   [disabled]="!!call.busy()" (confirmed)="deleteChosen()" />
              </div>
            </div>
          }
          <app-call-status [call]="call" />
          @if (state.call.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
          <div class="row"><button type="button" class="link" (click)="dialogs.importTests()">{{ 'tests.import' | t }}</button></div>
        </app-list-panel>
        <div detail><router-outlet /></div>
      </app-list-detail>
    }
  `,
  styles: `
    li.checkable {
      display: flex;
      align-items: center;
      gap: 0.35rem;
    }
    li.checkable > .item {
      flex: 1;
      min-width: 0;
    }
    .all {
      color: var(--muted);
    }
    .bulk {
      border-top: 1px solid var(--border);
      padding-top: 0.6rem;
    }
  `,
})
export class Tests {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly state = inject(TestsState);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly dialogs = inject(DialogsService);
  protected readonly call = new ViewCall();
  protected readonly OUTCOME = OUTCOME;
  protected readonly checked = signal<string[]>([]);
  protected readonly filter = signal('');
  protected readonly watch = signal(false);
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.state.tests().filter((test) => !words || (test.name + ' ' + test.request).toLowerCase().includes(words));
  });

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        this.checked.set([]);
        if (site) this.state.load(site);
        // the site changed after the first one: the test shown belongs to the other site
        if (before && site !== before) void this.router.navigate(['/tests']);
        before = site;
      });
    });
    // tests imported from a JTests file while the view is shown: read again
    let imports = this.dialogs.imported();
    effect(() => {
      const now = this.dialogs.imported();
      if (now === imports) return;
      imports = now;
      untracked(() => this.state.load(this.selection.selectedId()));
    });
    // what File ▸ Export tests… starts with: the tests checked, else the test shown
    this.dialogs.followChoice(() => ({
      tests: this.checked().length ? this.checked() : this.state.shown() ? [this.state.shown()!] : [],
      suites: [],
    }));
  }

  protected ticked(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }

  protected allChecked(): boolean {
    return this.filtered().length > 0 && this.filtered().every((test) => this.checked().includes(test.name));
  }

  protected check(name: string, checked: boolean): void {
    this.checked.update((names) => (checked ? [...names, name] : names.filter((n) => n !== name)));
  }

  protected checkAll(checked: boolean): void {
    this.checked.set(checked ? this.filtered().map((test) => test.name) : []);
  }

  /** A test is built in Build, where each step is tried as it is added. */
  protected newTest(): void {
    void this.router.navigate(['/build']);
  }

  protected runChosen(): void {
    const site = this.selection.selectedId();
    this.call.send('tests.starting', this.api.startRun(site, this.checked(), '', this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected makeSuite(): void {
    void this.router.navigate(['/suites', 'new'], { queryParams: { tests: this.checked().join(',') } });
  }

  protected deleteChosen(): void {
    const names = this.checked();
    const site = this.selection.selectedId();
    const next = (i: number): void => {
      if (i === names.length) {
        this.checked.set([]);
        this.state.load(site);
        if (this.state.shown() && names.includes(this.state.shown()!)) void this.router.navigate(['/tests']);
        return;
      }
      this.call.send('common.deleting', this.api.deleteTest(site, names[i]), () => next(i + 1));
    };
    next(0);
  }
}
