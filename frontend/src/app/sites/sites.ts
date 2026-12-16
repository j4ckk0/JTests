import { Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService } from '../api.service';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The sites under test: the list, + New site, and beside it the site chosen (its own route, /sites/shop) — its name
 * and address, its login for this session, its map — or its map's page (/sites/shop/map). The list outlives the
 * choice; the site worked on is marked in it.
 */
@Component({
  selector: 'app-sites',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ListDetail, ListPanel, TextPipe],
  template: `
    <h1>{{ 'sites.title' | t }}</h1>
    <app-list-detail>
      <app-list-panel list [title]="'sites.title' | t" [newLabel]="'sites.new' | t" [filterLabel]="'sites.filter' | t" [filterable]="selection.sites().length > 8" [(filter)]="filter"
                      (create)="create()">
        <ul class="items">
          @for (site of filtered(); track site.id) {
            <li>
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
  protected readonly filter = signal('');
  protected readonly folder = signal('');
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.selection.sites().filter((site) => !words || (site.name + ' ' + site.url).toLowerCase().includes(words));
  });

  constructor() {
    this.api.workspace().subscribe((workspace) => this.folder.set(workspace.folder));
  }

  protected create(): void {
    void this.router.navigate(['/sites', 'new']);
  }
}
