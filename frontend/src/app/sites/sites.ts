import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CheckAll, CheckedItems, showsOneOf, ticked } from '../shared/checked-items';
import { DeleteButton } from '../shared/delete-button';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The sites under test: the list, + New site, and beside it the site chosen (its own route, /sites/shop) — its name
 * and address, its login for this session, its map — or its map's page (/sites/shop/map). The list outlives the
 * choice; the site worked on is marked in it. Some checked in the list: delete them — a site with tests or suites is
 * refused, the server says so.
 */
@Component({
  selector: 'app-sites',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CallStatus, CheckAll, DeleteButton, ListDetail, ListPanel, TextPipe, TextCountPipe],
  template: `
    <h1>{{ 'sites.title' | t }}</h1>
    <app-list-detail>
      <app-list-panel list [title]="'sites.title' | t" [newLabel]="'sites.new' | t" [filterLabel]="'sites.filter' | t" [filterable]="selection.sites().length > 8" [(filter)]="filter"
                      (create)="create()">
        <app-check-all [items]="checks" />
        <ul class="items">
          @for (site of filtered(); track site.id) {
            <li class="checkable">
              <input type="checkbox" [attr.aria-label]="'list.choose' | t: site.name" [checked]="checks.has(site.id)"
                     (change)="checks.check(site.id, ticked($event))" />
              <a class="item" [routerLink]="['/sites', site.id]" routerLinkActive="chosen">
                <span class="item-name">{{ site.name }}</span>
                <span class="item-what">{{ site.url }}</span>
                @if (site.id === selection.selectedId()) {
                  <span class="badge passed">{{ 'sites.inUse' | t }}</span>
                }
              </a>
            </li>
          } @empty {
            <li class="empty">{{ (selection.sites().length ? 'sites.noMatch' : 'sites.none') | t }}</li>
          }
        </ul>
        @if (checks.count(); as count) {
          <div class="bulk stack-tight" [attr.aria-label]="'sites.chosenLabel' | t">
            <strong>{{ 'sites.chosen' | tn: count }}</strong>
            <div class="row">
              <app-delete-button [what]="count === 1 ? ('delete.site' | t: nameOf(checks.keys()[0])) : ('sites.deleteMany' | tn: count)"
                                 [consequence]="(count === 1 ? 'sites.deleteConsequence' : 'sites.deleteManyConsequence') | t"
                                 [disabled]="!!call.busy()" (confirmed)="deleteChosen()" />
            </div>
          </div>
        }
        <app-call-status [call]="call" />
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        @if (folder()) {
          <p class="muted">{{ 'sites.folder' | t: folder() }}</p>
        }
      </app-list-panel>
      <div detail><router-outlet /></div>
    </app-list-detail>
  `,
})
export class Sites {
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly filter = signal('');
  protected readonly folder = signal('');
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.selection.sites().filter((site) => !words || (site.name + ' ' + site.url).toLowerCase().includes(words));
  });
  protected readonly checks = new CheckedItems(computed(() => this.filtered().map((site) => site.id)));
  protected readonly ticked = ticked;

  constructor() {
    this.api.workspace().subscribe((workspace) => this.folder.set(workspace.folder));
  }

  protected create(): void {
    void this.router.navigate(['/sites', 'new']);
  }

  protected nameOf(id: string): string {
    return this.selection.sites().find((site) => site.id === id)?.name ?? id;
  }

  protected deleteChosen(): void {
    this.checks.deleteChecked(this.call, (id) => this.api.deleteSite(id), (deleted) => {
      this.selection.refreshSites();
      if (showsOneOf(this.router, deleted.map((name) => ['/sites', name]))) void this.router.navigate(['/sites']);
    });
  }
}
