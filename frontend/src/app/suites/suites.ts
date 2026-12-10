import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, SavedTest, TestSuite } from '../api.service';
import { CodeView } from '../shared/code-view';
import { DialogsService } from '../shared/dialogs.service';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/**
 * The site's suites: each one a JUnit suite of its tests, in their order. Made or changed here — a name, a title, the
 * tests picked and ordered —, run, exported with its tests, its Java class shown, deleted.
 */
@Component({
  selector: 'app-suites',
  imports: [RouterLink, CodeView],
  template: `
    <h1>Suites @if (selection.site(); as site) { <span class="muted">of {{ site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">Add the site to test first, in <a routerLink="/sites">Sites</a>.</p>
    } @else {
      <div class="columns">
        <section class="panel">
          <div class="row"><h2>Suites</h2><span class="grow"></span><button type="button" class="secondary" (click)="edit(undefined)">New suite</button></div>
          <ul class="suites">
            @for (suite of suites(); track suite.name) {
              <li [class.open]="editing()?.name === suite.name">
                <button type="button" class="link" (click)="edit(suite)">{{ suite.name }}</button>
                <span class="muted">{{ suite.title }} · {{ suite.tests.length }} test{{ suite.tests.length === 1 ? '' : 's' }}</span>
              </li>
            } @empty {
              <li class="muted">No suite yet.</li>
            }
          </ul>
        </section>

        <section class="panel stack">
          <h2>{{ editing() ? editing()!.name : 'New suite' }}</h2>
          <div class="grid">
            <label class="field">Name (a Java class) <input [value]="name()" (input)="name.set(value($event))" [disabled]="!!editing()" placeholder="SmokeTests" /></label>
            <label class="field">Title <input [value]="title()" (input)="title.set(value($event))" placeholder="The smoke tests" /></label>
          </div>
          <div class="pick">
            <div>
              <strong>In the suite, in this order</strong>
              <ol>
                @for (test of picked(); track test; let i = $index, last = $last) {
                  <li class="row">
                    <span class="grow">{{ test }}</span>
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
                  <li class="muted">{{ tests().length ? 'All are in the suite.' : 'No test yet.' }}</li>
                }
              </ul>
            </div>
          </div>
          <div class="row">
            <button type="button" (click)="save()" [disabled]="!!call.busy() || !name() || !picked().length">Save</button>
            @if (editing()) {
              <button type="button" (click)="startRun()" [disabled]="!!call.busy()">Run</button>
              <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> watch the browser</label>
              <button type="button" class="secondary" (click)="dialogs.exportTests({ tests: [], suites: shownSuite() })">Export…</button>
              <button type="button" class="danger" (click)="remove()" [disabled]="!!call.busy()">Delete</button>
            }
          </div>
          @if (call.busy(); as doing) {
            <p class="busy" role="status">{{ doing }}</p>
          }
          @if (call.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
          @if (editing() && source()) {
            <app-code-view [source]="source()" [fileName]="editing()!.name + '.java'" />
          }
        </section>
      </div>
    }
  `,
  styles: `
    .columns {
      display: grid;
      grid-template-columns: minmax(14rem, 1fr) minmax(0, 3fr);
      gap: 1rem;
      align-items: start;
    }
    @media (max-width: 900px) {
      .columns {
        grid-template-columns: 1fr;
      }
    }
    .suites {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 0.4rem;
    }
    .suites li {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      padding: 0.4rem 0.5rem;
      border-radius: 6px;
    }
    .suites li.open {
      background: var(--hover);
    }
    .pick {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 1rem;
    }
    .pick ol,
    .pick ul {
      padding-left: 1.2rem;
    }
    .pick ul {
      list-style: none;
      padding-left: 0;
    }
  `,
})
export class Suites {
  /** Tests to start a new suite with, from the Tests view: ?tests=A,B */
  readonly testsParam = input<string>('', { alias: 'tests' });
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly dialogs = inject(DialogsService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly suites = signal<TestSuite[]>([]);
  protected readonly tests = signal<SavedTest[]>([]);
  protected readonly editing = signal<TestSuite | undefined>(undefined);
  protected readonly name = signal('');
  protected readonly title = signal('');
  protected readonly picked = signal<string[]>([]);
  protected readonly source = signal('');
  protected readonly watch = signal(false);
  /** The suite shown, as the export takes it: its tests come with it. */
  protected readonly shownSuite = computed(() => (this.editing() ? [this.editing()!.name] : []));
  protected readonly unpicked = computed(() => this.tests().filter((test) => !this.picked().includes(test.name)));

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      if (!site) return;
      this.load(site);
      this.api.tests(site).subscribe((tests) => this.tests.set(tests));
      this.edit(undefined);
      const preset = this.testsParam();
      if (preset) this.picked.set(preset.split(',').filter(Boolean));
    });
    // tests and suites imported from a JTests file: read again
    effect(() => {
      if (!this.dialogs.imported()) return;
      untracked(() => {
        const site = this.selection.selectedId();
        this.load(site);
        this.api.tests(site).subscribe((tests) => this.tests.set(tests));
      });
    });
    this.dialogs.followChoice(() => ({ tests: [], suites: this.shownSuite() }));
  }

  protected edit(suite: TestSuite | undefined): void {
    this.editing.set(suite);
    this.name.set(suite?.name ?? '');
    this.title.set(suite?.title ?? '');
    this.picked.set(suite ? [...suite.tests] : []);
    this.source.set('');
    if (suite) this.api.source(this.selection.selectedId(), suite.name).subscribe((answer) => this.source.set(answer.source));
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

  protected save(): void {
    const site = this.selection.selectedId();
    this.call.send('Saving…', this.api.saveSuite(site, this.name(), this.title(), this.picked()), (suite) => {
      this.load(site);
      this.edit(suite);
    });
  }

  protected startRun(): void {
    this.call.send('Starting the run…', this.api.startRun(this.selection.selectedId(), [], this.name(), this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected remove(): void {
    if (!confirm(`Delete the suite ${this.name()}? Its tests stay.`)) return;
    const site = this.selection.selectedId();
    this.call.send('Deleting…', this.api.deleteSuite(site, this.name()), () => {
      this.load(site);
      this.edit(undefined);
    });
  }

  private load(site: string): void {
    this.api.suites(site).subscribe({ next: (suites) => this.suites.set(suites), error: (error) => this.call.fail(error) });
  }
}
