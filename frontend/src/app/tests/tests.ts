import { Component, effect, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ApiService, SavedTest } from '../api.service';
import { readText } from '../shared/download';
import { ExportControl } from '../shared/export-control';
import { LocalTime } from '../shared/local-time';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { ChosenFile, ImportPanel } from './import-panel';

/**
 * The site's tests: each one's request, its checks, its last result. Some chosen: run them — the browser hidden, or
 * shown to watch —, make a suite of them, export them, delete them. And a JTests file imported, after its preview.
 */
@Component({
  selector: 'app-tests',
  imports: [RouterLink, LocalTime, ExportControl, ImportPanel],
  template: `
    <h1>Tests @if (selection.site(); as site) { <span class="muted">of {{ site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">Add the site to test first, in <a routerLink="/sites">Sites</a>.</p>
    } @else {
      <section class="panel stack">
        <div class="row">
          <button type="button" (click)="runChosen()" [disabled]="!chosen().length || !!call.busy()">Run {{ chosen().length || '' }}</button>
          <label class="inline"><input type="checkbox" [checked]="watch()" (change)="watch.set($any($event.target).checked)" /> watch the browser</label>
          <button type="button" class="secondary" (click)="makeSuite()" [disabled]="!chosen().length">Make a suite of them</button>
          <app-export-control [tests]="chosen()" [disabled]="!chosen().length" [label]="'Export ' + (chosen().length || '')" />
          <button type="button" class="danger" (click)="deleteChosen()" [disabled]="!chosen().length || !!call.busy()">Delete</button>
          <button type="button" class="secondary" (click)="picker.click()">Import…</button>
          <input #picker type="file" accept=".json,application/json" hidden aria-label="The JTests file to import" (change)="chooseFile($any($event.target))" />
          <span class="grow"></span>
          <input placeholder="Filter" [value]="filter()" (input)="filter.set(value($event))" aria-label="Filter the tests" />
        </div>
        @if (call.busy(); as doing) {
          <p class="busy" role="status">{{ doing }}</p>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        @if (importing(); as file) {
          <app-import-panel [file]="file" (imported)="load(selection.selectedId())" (closed)="importing.set(undefined)" />
        }
        <table class="list">
          <thead>
            <tr>
              <th><input type="checkbox" aria-label="Choose them all" [checked]="allChosen()" (change)="chooseAll($any($event.target).checked)" /></th>
              <th>Test</th>
              <th>What it does</th>
              <th>Checks</th>
              <th>Last run</th>
            </tr>
          </thead>
          <tbody>
            @for (test of shown(); track test.name) {
              <tr>
                <td><input type="checkbox" [attr.aria-label]="'Choose ' + test.name" [checked]="chosen().includes(test.name)" (change)="choose(test.name, $any($event.target).checked)" /></td>
                <td><a [routerLink]="['/tests', test.name]">{{ test.name }}</a></td>
                <td>{{ test.writtenByHand ? 'written by hand' : test.request }}</td>
                <td>
                  @if (test.checks === 0) {
                    <span class="badge failed" title="It can only fail on an element it does not find">none</span>
                  } @else if (test.checks > 0) {
                    {{ test.checks }}
                  }
                </td>
                <td>
                  @if (test.lastStatus) {
                    <span class="badge {{ test.lastStatus }}">{{ test.lastStatus }}</span>
                    <span class="muted">{{ test.lastRunAt | localTime }}</span>
                  } @else {
                    <span class="muted">never</span>
                  }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="muted">No test yet: build one in <a routerLink="/build">Build</a>.</td></tr>
            }
          </tbody>
        </table>
      </section>
    }
  `,
  styles: `
  `,
})
export class Tests {
  protected readonly selection = inject(SiteSelectionService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly tests = signal<SavedTest[]>([]);
  protected readonly chosen = signal<string[]>([]);
  protected readonly filter = signal('');
  protected readonly watch = signal(false);
  /** The JTests file chosen to import, read: its preview shown, then the import. */
  protected readonly importing = signal<ChosenFile | undefined>(undefined);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      this.chosen.set([]);
      this.importing.set(undefined);
      if (site) this.load(site);
    });
  }

  protected shown(): SavedTest[] {
    const words = this.filter().toLowerCase();
    return this.tests().filter((test) => !words || (test.name + ' ' + test.request).toLowerCase().includes(words));
  }

  protected allChosen(): boolean {
    return this.shown().length > 0 && this.shown().every((test) => this.chosen().includes(test.name));
  }

  protected choose(name: string, chosen: boolean): void {
    this.chosen.update((names) => (chosen ? [...names, name] : names.filter((n) => n !== name)));
  }

  protected chooseAll(chosen: boolean): void {
    this.chosen.set(chosen ? this.shown().map((test) => test.name) : []);
  }

  protected runChosen(): void {
    const site = this.selection.selectedId();
    this.call.send('Starting the run…', this.api.startRun(site, this.chosen(), '', this.watch()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  protected makeSuite(): void {
    void this.router.navigate(['/suites'], { queryParams: { tests: this.chosen().join(',') } });
  }

  protected deleteChosen(): void {
    const names = this.chosen();
    if (!confirm(`Delete ${names.length === 1 ? names[0] : names.length + ' tests'}? Their Java files go too.`)) return;
    const site = this.selection.selectedId();
    const next = (i: number): void => {
      if (i === names.length) {
        this.chosen.set([]);
        this.load(site);
        return;
      }
      this.call.send('Deleting…', this.api.deleteTest(site, names[i]), () => next(i + 1));
    };
    next(0);
  }

  /** A JTests file chosen: its text read, for its preview. The picker is emptied, so that the same file can be chosen again. */
  protected chooseFile(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    readText(file).then(
      (text) => this.importing.set({ name: file.name, text }),
      () => this.call.fail(`${file.name} could not be read.`),
    );
  }

  protected load(site: string): void {
    this.call.send('Loading…', this.api.tests(site), (tests) => this.tests.set(tests));
  }
}
