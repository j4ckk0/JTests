import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, TestSuite } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CodeView } from '../shared/code-view';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { NameField } from '../shared/name-field';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { SuitesState } from './suites';

/**
 * The suite chosen in Suites' list (/suites/Smoke): run, export or delete it, change its title and its tests' order,
 * see its Java class. Or a new suite (/suites/new, the tests Tests chose already picked), created only under a name the
 * server accepts. With no suite chosen, it says how to begin.
 */
@Component({
  selector: 'app-suite-detail',
  imports: [NgTemplateOutlet, RouterLink, CallStatus, CodeView, DeleteButton, NameField, TextPipe, TextCountPipe],
  template: `
    @if (!name()) {
      <p class="panel muted">{{ 'suites.choose' | t }}</p>
    } @else if (creating()) {
      <form class="panel stack" (submit)="$event.preventDefault(); create()">
        <div class="detail-head"><h2>{{ 'suites.newTitle' | t }}</h2></div>
        <div class="grid">
          <app-name-field [label]="'suites.nameLabel' | t" placeholder="SmokeTests" [(value)]="newName" [(refusal)]="refusal" [(checking)]="checking" />
          <label class="field">{{ 'suites.titleLabel' | t }} <input [value]="title()" (input)="title.set(value($event))" [placeholder]="'suites.titlePlaceholder' | t" /></label>
        </div>
        <ng-container *ngTemplateOutlet="picker" />
        <div class="detail-actions">
          <button type="submit" [disabled]="!!call.busy() || !newName().trim() || checking() || !!refusal() || !picked().length">{{ 'suites.create' | t }}</button>
          <button type="button" class="secondary" (click)="leave()">{{ 'common.cancel' | t }}</button>
        </div>
        <app-call-status [call]="call" />
      </form>
    } @else if (suite(); as suite) {
      <section class="panel stack">
        <div class="detail-head">
          <h2>{{ suite.name }}</h2>
          <span class="muted">{{ suite.title }} · {{ 'suites.tests' | tn: suite.tests.length }}</span>
        </div>
        <div class="detail-actions">
          <button type="button" (click)="startRun()" [disabled]="!!call.busy()">{{ 'suites.run' | t }}</button>
          <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> {{ 'suites.watch' | t }}</label>
          <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: [], suites: [suite.name] })">{{ 'suites.export' | t }}</button>
          <app-delete-button [what]="'delete.suite' | t: suite.name" [consequence]="'suites.deleteConsequence' | t" [disabled]="!!call.busy()" (confirmed)="remove()" />
        </div>
        <app-call-status [call]="call" />
        <label class="field">{{ 'suites.titleLabel' | t }} <input [value]="title()" (input)="title.set(value($event))" [placeholder]="'suites.titlePlaceholder' | t" /></label>
        <ng-container *ngTemplateOutlet="picker" />
        <div class="row">
          <button type="button" (click)="save()" [disabled]="!!call.busy() || !changed() || !picked().length">{{ 'common.save' | t }}</button>
          @if (changed()) {
            <span class="muted">{{ 'suites.notSaved' | t }}</span>
            <button type="button" class="link" (click)="reset(suite)">{{ 'suites.undo' | t }}</button>
          }
        </div>
        @if (source()) {
          <details>
            <summary>{{ 'suites.javaClass' | t }}</summary>
            <app-code-view [source]="source()" [fileName]="suite.name + '.java'" />
          </details>
        }
      </section>
    } @else if (state.loaded()) {
      <p class="panel">{{ 'suites.unknown' | t: name() }} <a routerLink="/suites">{{ 'suites.back' | t }}</a></p>
    }

    <ng-template #picker>
      <div class="pick">
        <div>
          <strong>{{ 'suites.inOrder' | t }}</strong>
          <ol>
            @for (test of picked(); track test; let i = $index, last = $last) {
              <li class="row">
                <a class="grow" [routerLink]="['/tests', test]">{{ test }}</a>
                <button type="button" class="link" (click)="move(i, -1)" [disabled]="i === 0" [attr.aria-label]="'suites.up' | t">↑</button>
                <button type="button" class="link" (click)="move(i, 1)" [disabled]="last" [attr.aria-label]="'suites.down' | t">↓</button>
                <button type="button" class="link" (click)="unpick(test)">{{ 'suites.remove' | t }}</button>
              </li>
            } @empty {
              <li class="muted">{{ 'suites.addFromList' | t }}</li>
            }
          </ol>
        </div>
        <div>
          <strong>{{ 'suites.siteTests' | t }}</strong>
          <ul>
            @for (test of unpicked(); track test.name) {
              <li class="row"><span class="grow">{{ test.name }}</span><button type="button" class="link" (click)="pick(test.name)">{{ 'suites.add' | t }}</button></li>
            } @empty {
              <li class="muted">{{ (state.tests().length ? 'suites.allIn' : 'suites.noTest') | t }}</li>
            }
          </ul>
        </div>
      </div>
    </ng-template>
  `,
  styles: `
    .pick {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 1rem;
    }
    .pick ol {
      padding-left: 1.2rem;
    }
    .pick ul {
      list-style: none;
      padding-left: 0;
    }
    summary {
      cursor: pointer;
      color: var(--muted);
    }
  `,
})
export class SuiteDetail {
  /** The suite's name, as the route gives it; "new" for a suite being made; none, nothing chosen. */
  readonly name = input<string>();
  /** The tests Tests chose, to make a suite of: ?tests=OrderTea,Login. */
  readonly tests = input<string>();
  protected readonly state = inject(SuitesState);
  protected readonly dialogs = inject(DialogsService);
  private readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly creating = computed(() => this.name() === 'new');
  protected readonly suite = computed(() => this.state.suites().find((suite) => suite.name === this.name()));
  /** The suite shown's name, once the list has it: what changes only when another suite is shown. */
  private readonly shownName = computed(() => this.suite()?.name);
  protected readonly newName = signal('');
  protected readonly refusal = signal<string | null>(null);
  protected readonly checking = signal(false);
  protected readonly title = signal('');
  protected readonly picked = signal<string[]>([]);
  protected readonly watch = signal(false);
  protected readonly source = signal('');
  protected readonly unpicked = computed(() => this.state.tests().filter((test) => !this.picked().includes(test.name)));
  /** Whether the title or the tests differ from the suite saved. */
  protected readonly changed = computed(() => {
    const suite = this.suite();
    return !!suite && (this.title() !== suite.title || this.picked().join(',') !== suite.tests.join(','));
  });

  constructor() {
    // another suite shown, once the list has it: its title and tests as saved — a list read again keeps what is typed
    effect(() => {
      if (!this.shownName()) return;
      untracked(() => this.reset(this.suite()!));
    });
    // another route: nothing of the item before — its Java class, the message of its last call, a new suite's form
    effect(() => {
      const name = this.name();
      untracked(() => {
        this.source.set('');
        this.call.error.set(undefined);
        if (name && name !== 'new') {
          this.api.source(this.selection.selectedId(), name).subscribe((answer) => {
            if (this.name() === name) this.source.set(answer.source);
          });
        }
        if (name === 'new') {
          this.newName.set('');
          this.refusal.set(null);
          this.checking.set(false);
          this.title.set('');
          this.picked.set((this.tests() ?? '').split(',').filter(Boolean));
        }
      });
    });
    this.dialogs.followChoice(() => ({ tests: [], suites: this.suite() ? [this.suite()!.name] : [] }));
  }

  protected reset(suite: TestSuite): void {
    this.title.set(suite.title);
    this.picked.set([...suite.tests]);
  }

  protected pick(test: string): void {
    this.picked.update((tests) => [...tests, test]);
  }

  protected unpick(test: string): void {
    this.picked.update((tests) => tests.filter((t) => t !== test));
  }

  protected move(index: number, by: number): void {
    this.picked.update((tests) => {
      const moved = [...tests];
      [moved[index], moved[index + by]] = [moved[index + by], moved[index]];
      return moved;
    });
  }

  protected create(): void {
    const site = this.selection.selectedId();
    const name = this.newName().trim();
    this.call.send('suites.creating', this.api.saveSuite(site, name, this.title(), this.picked(), true), (suite) => {
      this.state.load(site);
      void this.router.navigate(['/suites', suite.name]);
    });
  }

  protected save(): void {
    const site = this.selection.selectedId();
    this.call.send('common.saving', this.api.saveSuite(site, this.name()!, this.title(), this.picked()), (saved) => {
      this.reset(saved);
      this.state.load(site);
      this.api.source(site, this.name()!).subscribe((answer) => this.source.set(answer.source));
    });
  }

  protected startRun(): void {
    this.call.send('suites.starting', this.api.startRun(this.selection.selectedId(), [], this.name()!, this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected remove(): void {
    const site = this.selection.selectedId();
    this.call.send('common.deleting', this.api.deleteSuite(site, this.name()!), () => {
      this.state.load(site);
      void this.router.navigate(['/suites']);
    });
  }

  protected leave(): void {
    void this.router.navigate(['/suites']);
  }
}
