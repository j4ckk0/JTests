import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, DocumentTests, DocumentsAnswer } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { CheckAll, CheckedItems, showsOneOf, ticked } from '../shared/checked-items';
import { DeleteButton } from '../shared/delete-button';
import { ListDetail } from '../shared/list-detail';
import { ListPanel } from '../shared/list-panel';
import { readAgainWhile } from '../shared/poll';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';

/** The site's documents as the server answers them — their proposals, the reading under way —, which Documents' list and the document shown beside it both read. */
@Injectable()
export class DocumentsState {
  private readonly api = inject(ApiService);
  private readonly selection = inject(SiteSelectionService);
  readonly answer = signal<DocumentsAnswer | undefined>(undefined);
  readonly call = new ViewCall();

  load(site: string): void {
    this.api.documents(site).subscribe({ next: (answer) => this.adopt(answer), error: (error) => this.call.fail(error) });
  }

  /** An answer of the server shown — unless it is another site's, come back after the user chose this one. */
  adopt(answer: DocumentsAnswer): void {
    if (answer.site === this.selection.selectedId()) this.answer.set(answer);
  }

  /** The documents read for the site; none before the server answered. */
  documents(): DocumentTests[] {
    return this.answer()?.documents ?? [];
  }
}

/**
 * The Documents view: the documents read for the site — a user manual, a specification — in a list, + Add a document to
 * read another (/documents/new), and beside it the document chosen (/documents/SwagLabsSpec) with the tests proposed
 * from it, to tick and build. Some checked in the list: forget their proposals.
 */
@Component({
  selector: 'app-documents',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, CallStatus, CheckAll, DeleteButton, ListDetail, ListPanel, TextPipe, TextCountPipe],
  providers: [DocumentsState],
  template: `
    <h1>{{ 'documents.title' | t }} @if (selection.site(); as site) { <span class="muted">{{ 'documents.ofSite' | t: site.name }}</span> }</h1>
    @if (!selection.site()) {
      <p class="panel">{{ 'documents.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
    } @else {
      <app-list-detail>
        <app-list-panel list [title]="'documents.title' | t" [newLabel]="'documents.add' | t" (create)="add()">
          <app-check-all [items]="checks" />
          <ul class="items">
            @if (reading(); as reading) {
              <li>
                <a class="item" routerLink="/documents/new" routerLinkActive="chosen">
                  <span class="item-name">{{ reading.document }}</span>
                  <span class="item-what"><span class="badge running">{{ 'documents.readingRow' | t }}</span></span>
                </a>
              </li>
            }
            @for (document of state.documents(); track document.name) {
              <li class="checkable">
                <input type="checkbox" [attr.aria-label]="'list.choose' | t: document.name" [checked]="checks.has(document.name)"
                       (change)="checks.check(document.name, ticked($event))" />
                <a class="item" [routerLink]="['/documents', document.name]" routerLinkActive="chosen">
                  <span class="item-name">{{ document.name }}</span>
                  <span class="item-what">{{ document.file }} · {{ 'documents.proposed' | tn: document.proposals.length }} · {{ 'documents.builtCount' | tn: built(document) }}</span>
                </a>
              </li>
            } @empty {
              @if (state.answer() && !reading()) {
                <li class="empty">{{ 'documents.none' | t }}</li>
              }
            }
          </ul>
          @if (checks.count(); as count) {
            <div class="bulk stack-tight" [attr.aria-label]="'documents.chosenLabel' | t">
              <strong>{{ 'documents.chosen' | tn: count }}</strong>
              <div class="row">
                <app-delete-button [what]="count === 1 ? ('documents.deleteWhat' | t: checks.keys()[0]) : ('documents.deleteMany' | tn: count)"
                                   [consequence]="'documents.deleteConsequence' | t" [label]="'documents.forget' | t"
                                   [disabled]="!!call.busy()" (confirmed)="forgetChosen()" />
              </div>
            </div>
          }
          <app-call-status [call]="call" />
          @if (state.call.error(); as error) {
            <p class="error" role="alert">{{ error }}</p>
          }
        </app-list-panel>
        <div detail><router-outlet /></div>
      </app-list-detail>
    }
  `,
})
export class Documents {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly state = inject(DocumentsState);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly checks = new CheckedItems(computed(() => this.state.documents().map((document) => document.name)));
  protected readonly ticked = ticked;
  /** The document being read, not in the list until it is read. */
  protected readonly reading = computed(() => {
    const reading = this.state.answer()?.reading;
    return reading?.running ? reading : undefined;
  });

  constructor() {
    let before = '';
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        this.checks.clear();
        if (site) this.state.load(site);
        // the site changed after the first one: the document shown belongs to the other site
        if (before && site !== before) void this.router.navigate(['/documents']);
        before = site;
      });
    });
    // while a document is read, how far the reading is is read again
    readAgainWhile(() => !!this.state.answer()?.reading.running, () => this.state.load(this.selection.selectedId()), 1500);
  }

  protected built(document: DocumentTests): number {
    return document.proposals.filter((proposal) => proposal.built).length;
  }

  protected add(): void {
    void this.router.navigate(['/documents', 'new']);
  }

  protected forgetChosen(): void {
    const site = this.selection.selectedId();
    this.checks.deleteChecked(this.call, (name) => this.api.deleteDocument(site, name), (forgotten) => {
      this.state.load(site);
      if (showsOneOf(this.router, forgotten.map((name) => ['/documents', name]))) void this.router.navigate(['/documents']);
    });
  }
}
