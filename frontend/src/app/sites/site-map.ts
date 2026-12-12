import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ApiService, SiteMapView } from '../api.service';
import { CodeView } from '../shared/code-view';
import { SiteMapStatus } from '../shared/site-map-status';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A site's map: its analysis, the user's notes for the model, and its file as it is. */
@Component({
  selector: 'app-site-map',
  imports: [RouterLink, CodeView, SiteMapStatus],
  template: `
    <div class="detail-head">
      <h2>Site map of {{ name() }}</h2>
      <a [routerLink]="['/sites', id()]">← {{ name() }}</a>
    </div>
    <div class="stack">
      <section class="panel">
        <app-site-map-status [site]="id()" (changed)="show($event)" />
        @if (map()?.summary; as summary) {
          <p class="summary">{{ summary }}</p>
        }
        @if (map()?.describedBy; as model) {
          <p class="muted small">
            What each page is for, and its other names, were written by {{ model }}, and are written again at each
            analysis: to correct one for good, say it in the notes.
          </p>
        }
        <p class="muted small">
          JTests opens the site out of sight, logged in with the login given in the bar above, and follows its links,
          3 deep and 30 pages at most, opening its menus and tabs for the links they hold. It presses no other button
          and sends no form, never follows a link like Log out, Reset or Delete, nor clicks one named like an action
          (Add, Buy, Save…). Then the language model chosen is asked, in a short question per 15 pages, what each page
          found is for and what people call it. A page your tests reach in Build behind a button or a form is added,
          with the button that leads there, and kept by the next analysis. Analyse only a site you may test.
        </p>
      </section>

      <section class="panel">
        <h2>Notes</h2>
        <p class="muted small">
          Given to the model with the map, and kept when the site is analysed again: what a page is called, where
          something is, what never to press. Never a password.
        </p>
        <textarea rows="5" [value]="notes()" (input)="edit(value($event))" aria-label="Notes"
          placeholder="The products page is called Inventory. Never press Reset App State."></textarea>
        <div class="row">
          <button type="button" (click)="saveNotes()" [disabled]="!!call.busy() || !edited()">Save the notes</button>
          @if (call.error(); as error) {
            <span class="error">{{ error }}</span>
          }
        </div>
      </section>

      @if (map()?.markdown; as markdown) {
        <section class="panel">
          <h2>Its file</h2>
          <p class="muted small">{{ map()!.file }} — yours to read and to write in, under “Notes”.</p>
          <app-code-view [source]="markdown" fileName="site.md" />
        </section>
      }
    </div>
  `,
  styles: `
    .small {
      font-size: 0.85rem;
    }
    .summary {
      margin: 0.5rem 0 0;
      font-weight: 600;
    }
    textarea {
      width: 100%;
      box-sizing: border-box;
      margin-bottom: 0.5rem;
    }
  `,
})
export class SiteMap {
  readonly id = input.required<string>();
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;
  protected readonly map = signal<SiteMapView | null>(null);
  protected readonly notes = signal('');
  /** Whether the notes were changed since they were read or saved. */
  protected readonly edited = signal(false);
  protected readonly name = computed(() => this.selection.sites().find((site) => site.id === this.id())?.name ?? this.id());

  protected show(map: SiteMapView): void {
    this.map.set(map);
    if (!this.edited()) this.notes.set(map.notes);
  }

  protected edit(notes: string): void {
    this.notes.set(notes);
    this.edited.set(true);
  }

  protected saveNotes(): void {
    this.call.send('Saving…', this.api.saveSiteNotes(this.id(), this.notes()), (map) => {
      this.edited.set(false);
      this.show(map);
    });
  }
}
