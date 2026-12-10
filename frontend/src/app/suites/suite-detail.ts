import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, TestSuite } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CodeView } from '../shared/code-view';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { NameField } from '../shared/name-field';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { SuitesState } from './suites';

/**
 * The suite chosen in Suites' list (/suites/Smoke), or a new one (/suites/new, the tests Tests chose already picked):
 * its name and title, then its actions — Run first, Delete last, asked again in the page —, the tests it runs in their
 * order, picked among the site's, and its Java class. A name nothing was chosen for shows how to begin.
 */
@Component({
  selector: 'app-suite-detail',
  imports: [NgTemplateOutlet, RouterLink, CallStatus, CodeView, DeleteButton, NameField],
  template: `
    @if (!name()) {
      <p class="panel muted">Choose a suite in the list, or + New suite to make one of the site's tests.</p>
    } @else if (creating()) {
      <form class="panel stack" (submit)="$event.preventDefault(); create()">
        <div class="detail-head"><h2>New suite</h2></div>
        <div class="grid">
          <app-name-field label="Name (a Java class)" placeholder="SmokeTests" [(value)]="newName" [(refusal)]="refusal" [(checking)]="checking" />
          <label class="field">Title <input [value]="title()" (input)="title.set(value($event))" placeholder="The smoke tests" /></label>
        </div>
        <ng-container *ngTemplateOutlet="picker" />
        <div class="detail-actions">
          <button type="submit" [disabled]="!!call.busy() || !newName().trim() || checking() || !!refusal() || !picked().length">Create suite</button>
          <button type="button" class="secondary" (click)="leave()">Cancel</button>
        </div>
        <app-call-status [call]="call" />
      </form>
    } @else if (suite(); as suite) {
      <section class="panel stack">
        <div class="detail-head">
          <h2>{{ suite.name }}</h2>
          <span class="muted">{{ suite.title }} · {{ suite.tests.length }} test{{ suite.tests.length === 1 ? '' : 's' }}</span>
        </div>
        <div class="detail-actions">
          <button type="button" (click)="startRun()" [disabled]="!!call.busy()">Run</button>
          <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> watch the browser</label>
          <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: [], suites: [suite.name] })">Export…</button>
          <app-delete-button [what]="'the suite ' + suite.name" consequence="Its tests stay." [disabled]="!!call.busy()" (confirmed)="remove()" />
        </div>
        <app-call-status [call]="call" />
        <label class="field">Title <input [value]="title()" (input)="title.set(value($event))" placeholder="The smoke tests" /></label>
        <ng-container *ngTemplateOutlet="picker" />
        <div class="row">
          <button type="button" (click)="save()" [disabled]="!!call.busy() || !changed() || !picked().length">Save</button>
          @if (changed()) {
            <span class="muted">Not saved yet.</span>
            <button type="button" class="link" (click)="reset(suite)">Undo the changes</button>
          }
        </div>
        @if (source()) {
          <details>
            <summary>Its Java class</summary>
            <app-code-view [source]="source()" [fileName]="suite.name + '.java'" />
          </details>
        }
      </section>
    } @else if (state.loaded()) {
      <p class="panel">This site has no suite {{ name() }}. <a routerLink="/suites">Back to the suites</a></p>
    }

    <ng-template #picker>
      <div class="pick">
        <div>
          <strong>In the suite, in this order</strong>
          <ol>
            @for (test of picked(); track test; let i = $index, last = $last) {
              <li class="row">
                <a class="grow" [routerLink]="['/tests', test]">{{ test }}</a>
                <button type="button" class="link" (click)="move(i, -1)" [disabled]="i === 0" aria-label="Up">↑</button>
                <button type="button" class="link" (click)="move(i, 1)" [disabled]="last" aria-label="Down">↓</button>
                <button type="button" class="link" (click)="unpick(test)">remove</button>
              </li>
            } @empty {
              <li class="muted">Add tests from the list.</li>
            }
          </ol>
        </div>
        <div>
          <strong>The site's tests</strong>
          <ul>
            @for (test of unpicked(); track test.name) {
              <li class="row"><span class="grow">{{ test.name }}</span><button type="button" class="link" (click)="pick(test.name)">add</button></li>
            } @empty {
              <li class="muted">{{ state.tests().length ? 'All are in the suite.' : 'No test yet.' }}</li>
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
    this.call.send('Creating…', this.api.saveSuite(site, name, this.title(), this.picked(), true), (suite) => {
      this.state.load(site);
      void this.router.navigate(['/suites', suite.name]);
    });
  }

  protected save(): void {
    const site = this.selection.selectedId();
    this.call.send('Saving…', this.api.saveSuite(site, this.name()!, this.title(), this.picked()), (saved) => {
      this.reset(saved);
      this.state.load(site);
      this.api.source(site, this.name()!).subscribe((answer) => this.source.set(answer.source));
    });
  }

  protected startRun(): void {
    this.call.send('Starting the run…', this.api.startRun(this.selection.selectedId(), [], this.name()!, this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected remove(): void {
    const site = this.selection.selectedId();
    this.call.send('Deleting…', this.api.deleteSuite(site, this.name()!), () => {
      this.state.load(site);
      void this.router.navigate(['/suites']);
    });
  }

  protected leave(): void {
    void this.router.navigate(['/suites']);
  }
}
