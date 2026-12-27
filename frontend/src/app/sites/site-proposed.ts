import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, SiteProposals } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CheckedItems } from '../shared/checked-items';
import { readAgainWhile } from '../shared/poll';
import { SiteMapStatus } from '../shared/site-map-status';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The tests proposed from a site's map (/sites/shop/proposed): what the site is for, as the model says it when asked;
 * what users do, then the pages, to tick and build — the server builds them out of sight, one after the other —; each
 * then with the test it became, or why it could not be built.
 */
@Component({
  selector: 'app-site-proposed',
  imports: [NgTemplateOutlet, RouterLink, CallStatus, SiteMapStatus, TextPipe, TextCountPipe],
  template: `
    <div class="detail-head">
      <h2>{{ 'proposed.title' | t: name() }}</h2>
      <a [routerLink]="['/sites', id()]">← {{ name() }}</a>
    </div>
    @if (state(); as state) {
      <section class="panel stack">
        <p class="muted what">{{ 'proposed.what' | t }}</p>
        <app-site-map-status [site]="id()" (changed)="mapped($event.running, $event.analysedAt)" />
        @if (!state.tests.length) {
          <p class="what">{{ (state.analysedAt ? 'proposed.nothing' : 'proposed.none') | t }}</p>
        } @else {
          <p class="what purpose">
            <span class="muted">{{ 'proposed.purpose' | t }}</span> {{ state.purpose || ('proposed.purposeUnknown' | t) }}
            <button type="button" class="link" (click)="askPurpose()" [disabled]="!!call.busy()">{{ (state.purpose ? 'proposed.askAgain' : 'proposed.askPurpose') | t }}</button>
          </p>
          @if (!state.complete) {
            <p class="muted small">{{ 'proposed.partial' | t }}</p>
          }
          @if (!loginSet()) {
            <p class="hint">{{ 'proposed.login' | t }} <a [routerLink]="['/sites', id()]">{{ 'proposed.giveLogin' | t }}</a></p>
          }
          <div class="row build">
            @if (state.building.running) {
              <span class="badge running">{{ 'proposed.building' | t: state.building.done + 1 : state.building.of : state.building.title }}</span>
              <button type="button" class="secondary" (click)="stop()" [disabled]="!!call.busy() || stopping()">{{ (stopping() ? 'proposed.stopping' : 'proposed.stop') | t }}</button>
            } @else if (checked.count()) {
              <button type="button" (click)="build()" [disabled]="!!call.busy()">{{ 'proposed.build' | tn: checked.count() }}</button>
            } @else {
              <span class="muted">{{ (checked.shown().length ? 'proposed.tickFirst' : 'proposed.allBuilt') | t }}</span>
            }
            @if (state.suite) {
              <a [routerLink]="['/suites', state.suite]">{{ 'proposed.suite' | t }}</a>
            }
          </div>
          @if (state.building.waiting) {
            <p class="hint" role="status">{{ state.building.waiting }}</p>
          }
          @if (state.building.note) {
            <p class="what" role="status">{{ state.building.note }}</p>
          }
          <app-call-status [call]="call" />
          @if (checked.shown().length > 1) {
            <label class="inline muted">
              <input type="checkbox" [checked]="checked.allChecked()" (change)="checked.checkAll($any($event.target).checked)" [attr.aria-label]="'list.chooseAll' | t" [disabled]="state.building.running" />
              {{ 'list.all' | t }}
            </label>
          }
          @if (forms().length) {
            <h3>{{ 'proposed.forms' | t }}</h3>
            <ng-container [ngTemplateOutlet]="list" [ngTemplateOutletContext]="{ $implicit: forms() }" />
            <p class="muted small">{{ 'proposed.writesHint' | t }}</p>
          }
          @if (pages().length) {
            <h3>{{ 'proposed.pages' | t }}</h3>
            <ng-container [ngTemplateOutlet]="list" [ngTemplateOutletContext]="{ $implicit: pages() }" />
          }
          <ng-template #list let-tests>
            <ul class="proposals">
              @for (test of tests; track test.key) {
                <li>
                  @if (test.test) {
                    <span class="badge passed">{{ 'proposed.built' | t }}</span>
                  } @else {
                    <input type="checkbox" [checked]="checked.has(test.key)" [attr.aria-label]="'proposed.chooseIt' | t: test.title"
                           (change)="checked.check(test.key, $any($event.target).checked)" [disabled]="state.building.running" />
                  }
                  <div class="grow">
                    <span class="name">{{ test.title }}</span>
                    @if (test.writes) {
                      <span class="badge writes">{{ 'proposed.writes' | t }}</span>
                    }
                    @if (test.test) {
                      <a [routerLink]="['/tests', test.test]">{{ test.test }}</a>
                    }
                    <span class="muted small does">{{ test.does }}</span>
                    @if (test.why) {
                      <span class="small error">{{ test.why }}</span>
                    }
                  </div>
                </li>
              }
            </ul>
          </ng-template>
        }
      </section>
    } @else {
      <app-call-status [call]="call" />
    }
  `,
  styles: `
    h3,
    .what,
    .small {
      margin: 0;
    }
    h3 {
      font-size: 1rem;
    }
    .small {
      font-size: 0.85rem;
    }
    .hint {
      margin: 0;
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--border);
    }
    .proposals {
      list-style: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
    }
    .proposals li {
      display: flex;
      align-items: flex-start;
      gap: 0.6rem;
    }
    .grow {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .name {
      font-weight: 600;
      margin-right: 0.5rem;
    }
    .writes {
      margin-right: 0.5rem;
    }
    .does,
    .proposals .error {
      display: block;
    }
  `,
})
export class SiteProposed {
  readonly id = input.required<string>();
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly state = signal<SiteProposals | null>(null);
  /** Whether Stop was asked: the test under way is finished first. */
  protected readonly stopping = signal(false);
  protected readonly forms = computed(() => (this.state()?.tests ?? []).filter((test) => test.kind !== 'page'));
  protected readonly pages = computed(() => (this.state()?.tests ?? []).filter((test) => test.kind === 'page'));
  /** The tests ticked, among those not built yet. */
  protected readonly checked = new CheckedItems(computed(() => (this.state()?.tests ?? []).filter((test) => !test.test).map((test) => test.key)));
  private readonly site = computed(() => this.selection.sites().find((site) => site.id === this.id()));
  protected readonly name = computed(() => this.site()?.name ?? this.id());
  protected readonly loginSet = computed(() => this.site()?.loginSet ?? true);
  /** When the map the proposals were read from was made. */
  private mapOf = '';

  constructor() {
    effect(() => {
      const site = this.id();
      untracked(() => {
        this.state.set(null);
        this.checked.clear();
        this.load(site);
      });
    });
    readAgainWhile(() => !!this.state()?.building.running, () => this.load(this.id()), 1000);
  }

  private load(site: string): void {
    this.api.proposedTests(site).subscribe({ next: (state) => this.show(state), error: (error) => this.call.fail(error) });
  }

  private show(state: SiteProposals): void {
    if (state.site !== this.id()) return;
    if (!state.building.running) this.stopping.set(false);
    this.mapOf = state.analysedAt;
    this.state.set(state);
  }

  /** The site analysed again: its proposals are read from its new map. */
  protected mapped(running: boolean, analysedAt: string): void {
    if (!running && this.state() && analysedAt !== this.mapOf) {
      this.mapOf = analysedAt;
      this.load(this.id());
    }
  }

  protected build(): void {
    this.call.send('proposed.starting', this.api.buildProposed(this.id(), [...this.checked.keys()]), (state) => this.show(state));
  }

  protected stop(): void {
    this.stopping.set(true);
    this.call.send('proposed.stopping', this.api.stopProposed(this.id()), (state) => this.show(state));
  }

  protected askPurpose(): void {
    this.call.send('proposed.asking', this.api.askPurpose(this.id()), (state) => this.show(state));
  }
}
