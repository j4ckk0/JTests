import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, SiteMapView } from '../api.service';
import { CodeView } from '../shared/code-view';
import { SiteMapStatus } from '../shared/site-map-status';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** A site's map: its analysis, the user's notes for the model, and its file as it is. */
@Component({
  selector: 'app-site-map',
  imports: [RouterLink, CodeView, SiteMapStatus, TextPipe],
  template: `
    <div class="detail-head">
      <h2>{{ 'siteMap.title' | t: name() }}</h2>
      <a [routerLink]="['/sites', id()]">← {{ name() }}</a>
      <a [routerLink]="['/sites', id(), 'proposed']">{{ 'proposed.link' | t }}</a>
    </div>
    <div class="stack">
      <section class="panel">
        <app-site-map-status [site]="id()" (changed)="show($event)" />
        @if (map()?.summary; as summary) {
          <p class="summary">{{ summary }}</p>
        }
        @if (map()?.describedBy; as model) {
          <p class="muted small">{{ 'siteMap.describedBy' | t: model }}</p>
        }
        <p class="muted small">{{ 'siteMap.how' | t }}</p>
      </section>

      <section class="panel">
        <h2>{{ 'siteMap.notes' | t }}</h2>
        <p class="muted small">{{ 'siteMap.notesHint' | t }}</p>
        <textarea rows="5" [value]="notes()" (input)="edit(value($event))" [attr.aria-label]="'siteMap.notes' | t"
          [placeholder]="'siteMap.notesPlaceholder' | t"></textarea>
        <div class="row">
          <button type="button" (click)="saveNotes()" [disabled]="!!call.busy() || !edited()">{{ 'siteMap.saveNotes' | t }}</button>
          @if (call.error(); as error) {
            <span class="error">{{ error }}</span>
          }
        </div>
      </section>

      @if (map()?.markdown; as markdown) {
        <section class="panel">
          <h2>{{ 'siteMap.file' | t }}</h2>
          <p class="muted small">{{ 'siteMap.fileHint' | t: map()!.file }}</p>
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
    this.call.send('common.saving', this.api.saveSiteNotes(this.id(), this.notes()), (map) => {
      this.edited.set(false);
      this.show(map);
    });
  }
}
