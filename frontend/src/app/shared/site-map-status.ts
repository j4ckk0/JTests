import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { TextCountPipe } from './text-count';
import { ApiService, SiteMapView } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { ViewCall, valueOf } from './view-call';

/**
 * A site's map in one line: how many pages it knows, or its analysis under way; with Analyse, Stop and See it. A site
 * whose login was not given this session is asked for it first — or said to have none —: the pages behind a login
 * are mapped logged in.
 */
@Component({
  selector: 'app-site-map-status',
  imports: [RouterLink, TextPipe, TextCountPipe],
  template: `
    @if (asking()) {
      <form class="ask-login" (submit)="$event.preventDefault(); analyseWithLogin()">
        <span class="muted">{{ 'mapStatus.askLogin' | t }}</span>
        <span class="row">
          <input autocomplete="off" data-1p-ignore data-lpignore="true" [placeholder]="'login.usernamePlaceholder' | t" [attr.aria-label]="'login.username' | t" [value]="username()"
            (input)="username.set(value($event))" />
          <input type="password" autocomplete="off" data-1p-ignore data-lpignore="true" [placeholder]="'login.passwordPlaceholder' | t" [attr.aria-label]="'login.password' | t"
            [value]="password()" (input)="password.set(value($event))" />
          <button type="submit" [disabled]="!!call.busy() || !username() || !password()">{{ 'mapStatus.logInAndAnalyse' | t }}</button>
        </span>
        <span>
          <button type="button" class="link" (click)="start()" [disabled]="!!call.busy()">{{ 'mapStatus.noLogin' | t }}</button> ·
          <button type="button" class="link" (click)="asking.set(false)">{{ 'common.cancel' | t }}</button>
        </span>
      </form>
    } @else if (map(); as map) {
      <p class="map-status muted">
        @if (map.running) {
          <span class="spinner" aria-hidden="true"></span>
          @if (map.naming) {
            {{ 'mapStatus.naming' | tn: map.found }}
          } @else {
            {{ map.at ? ('mapStatus.analysingAt' | tn: map.found : map.at) : ('mapStatus.analysing' | tn: map.found) }}
          }
          <button type="button" class="link" (click)="stop()" [disabled]="!!call.busy()">{{ 'mapStatus.stop' | t }}</button>
        } @else if (map.pages) {
          <span class="badge" [class.passed]="map.complete"
            [title]="(map.complete ? 'mapStatus.complete' : 'mapStatus.partial') | t">
            {{ map.complete ? ('mapStatus.pages' | tn: map.pages) : ('mapStatus.pagesPartial' | tn: map.pages) }}
          </span>
          {{ 'mapStatus.analysedAt' | t: map.analysedAt }}
          <a [routerLink]="['/sites', map.site, 'map']">{{ 'mapStatus.seeIt' | t }}</a> ·
          <button type="button" class="link" (click)="analyse()" [disabled]="!!call.busy()" [title]="'mapStatus.hint' | t">{{ 'mapStatus.analyseAgain' | t }}</button>
        } @else {
          {{ 'mapStatus.none' | t }}
          <button type="button" class="link" (click)="analyse()" [disabled]="!!call.busy()" [title]="'mapStatus.hint' | t">{{ 'mapStatus.analyse' | t }}</button>
          @if (map.notes) {
            · <a [routerLink]="['/sites', map.site, 'map']">{{ 'mapStatus.notes' | t }}</a>
          }
        }
        @if (!map.running && map.note) {
          <span class="note">{{ map.note }}
            @if (map.needsLogin) {
              <button type="button" class="link" (click)="asking.set(true)">{{ 'mapStatus.giveLogin' | t }}</button>
            }
          </span>
        }
      </p>
    }
    @if (call.error(); as error) {
      <p class="map-status error" role="alert">{{ error }}</p>
    }
  `,
  styles: `
    .map-status {
      margin: 0.35rem 0 0;
      font-size: 0.85rem;
    }
    .note {
      display: block;
    }
    .ask-login {
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
      margin: 0.35rem 0 0;
      font-size: 0.85rem;
    }
    .ask-login input {
      min-width: 0;
      flex: 1;
    }
    .spinner {
      display: inline-block;
      width: 0.7rem;
      height: 0.7rem;
      border: 2px solid var(--border);
      border-top-color: var(--accent);
      border-radius: 50%;
      vertical-align: -0.1rem;
      animation: spin 0.8s linear infinite;
    }
    @keyframes spin {
      to {
        transform: rotate(360deg);
      }
    }
  `,
})
export class SiteMapStatus {
  readonly site = input.required<string>();
  /** The map each time it is read: a view showing its file follows it. */
  readonly changed = output<SiteMapView>();
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly map = signal<SiteMapView | null>(null);
  /** Whether the site's login is asked for, before an analysis. */
  protected readonly asking = signal(false);
  protected readonly username = signal('');
  protected readonly password = signal('');

  constructor() {
    effect(() => {
      const site = this.site();
      untracked(() => {
        this.map.set(null);
        this.asking.set(false);
        if (site) this.load(site);
      });
    });
    // while the analysis runs, it is read again every second
    effect((onCleanup) => {
      const map = this.map();
      if (!map?.running) return;
      const timer = setTimeout(() => this.load(map.site), 1000);
      onCleanup(() => clearTimeout(timer));
    });
  }

  private load(site: string): void {
    this.api.siteMap(site).subscribe({ next: (map) => this.show(map), error: (error) => this.call.fail(error) });
  }

  private show(map: SiteMapView): void {
    if (map.site !== this.site()) return;
    this.map.set(map);
    this.changed.emit(map);
  }

  /** Analyses the site; its login asked for first when none was given this session. */
  protected analyse(): void {
    const site = this.selection.sites().find((one) => one.id === this.site());
    if (site && !site.loginSet) {
      this.asking.set(true);
      return;
    }
    this.start();
  }

  /** The login given for the session, then the analysis started with it. */
  protected analyseWithLogin(): void {
    this.call.send('common.working', this.api.setLogin(this.site(), this.username(), this.password()), (saved) => {
      this.selection.updated(saved);
      this.password.set('');
      this.start();
    });
  }

  protected start(): void {
    this.asking.set(false);
    this.call.send('common.working', this.api.analyseSite(this.site()), (map) => this.show(map));
  }

  protected stop(): void {
    this.call.send('common.working', this.api.stopSiteAnalysis(this.site()), (map) => this.show(map));
  }
}
