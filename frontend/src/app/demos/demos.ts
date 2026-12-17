import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { LocalTime } from '../shared/local-time';
import { readEveryWhile } from '../shared/poll';
import { SiteSelectionService } from '../site-selection.service';
import { DemosService } from './demos.service';
import { FORMAT_NAMES, demoLink, kilobytes, megabytes } from './demo-detail';

/**
 * The demos' movies, newest first — every site's, the exports folder holds them all; those of the site in use marked
 * —, and beside it the movie chosen (its own route, /demos/<name>/<format>), or a new demo (/demos/new), filmed in
 * Build.
 */
@Component({
  selector: 'app-demos',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ListDetail, ListPanel, LocalTime, TextPipe],
  template: `
    <h1>{{ 'demos.title' | t }}</h1>
    <app-list-detail>
      <app-list-panel list [title]="'demos.title' | t" [newLabel]="'demos.new' | t" (create)="newDemo()"
        [filterLabel]="'demos.filter' | t" [filterable]="movies().length > 8" [(filter)]="filter">
        <ul class="items">
          @for (movie of filtered(); track movie.fileName) {
            <li>
              <a class="item" [routerLink]="link(movie.fileName)" routerLinkActive="chosen">
                <span class="item-name">{{ movie.test }}</span>
                <span class="item-what">{{ movie.when | localTime }} · {{ formats[movie.format] }} · {{ movie.size < 1000000 ? ('demos.sizeKb' | t: kilobytes(movie.size)) : ('demos.size' | t: megabytes(movie.size)) }}</span>
                @if (ofThisSite().has(movie.test)) {
                  <span class="badge" [title]="'demos.thisSiteTitle' | t">{{ 'demos.thisSite' | t }}</span>
                }
              </a>
            </li>
          } @empty {
            <li class="empty">{{ (movies().length ? 'demos.noMatch' : 'demos.none') | t }}</li>
          }
        </ul>
        @if (demos.call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
      </app-list-panel>
      <div detail><router-outlet /></div>
    </app-list-detail>
  `,
})
export class Demos {
  protected readonly demos = inject(DemosService);
  private readonly selection = inject(SiteSelectionService);
  private readonly router = inject(Router);
  protected readonly formats = FORMAT_NAMES;
  protected readonly megabytes = megabytes;
  protected readonly kilobytes = kilobytes;
  protected readonly link = demoLink;
  protected readonly filter = signal('');
  protected readonly movies = computed(() => this.demos.state()?.movies ?? []);
  protected readonly ofThisSite = computed(() => new Set(this.demos.tests().map((test) => test.name)));
  protected readonly filtered = computed(() => {
    const words = this.filter().toLowerCase();
    return this.movies().filter((movie) => !words || (movie.test + ' ' + movie.fileName).toLowerCase().includes(words));
  });

  constructor() {
    this.demos.load();
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => this.demos.loadTests(site));
    });
    // a conversion under way: its movie comes in the list once written
    readEveryWhile(() => this.demos.state()?.conversion?.status === 'converting', () => this.demos.load(), 1000);
  }

  protected newDemo(): void {
    void this.router.navigate(['/demos', 'new']);
  }
}
