import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';
import { TextPipe } from '@jtools/web';
import { ApiService, DocumentTests, DocumentsAnswer } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { CallStatus } from '../shared/call-status';
import { DeleteButton } from '../shared/delete-button';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { DocumentsState } from './documents';

/**
 * The document chosen in Documents' list (/documents/SwagLabsSpec): the tests proposed from it, to edit, tick and build —
 * Build makes the ticked ones one after the other, each going into the document's suite as it is saved —, its
 * proposals forgotten. Or a document to add (/documents/new): the file sent as it is, the server reading it with the
 * language model and the site's map, then the document shown once read. With none chosen, it says what Documents is for.
 */
@Component({
  selector: 'app-document-detail',
  imports: [RouterLink, CallStatus, DeleteButton, TextPipe, TextCountPipe],
  template: `
    @if (!name()) {
      <section class="panel stack-tight">
        <p class="what">{{ 'documents.what' | t }}</p>
        <p class="muted">{{ 'documents.chooseOne' | t }}</p>
      </section>
    } @else if (adding()) {
      @if (state.answer(); as answer) {
        <section class="panel stack" [attr.aria-label]="'documents.addTitle' | t">
          <div class="detail-head"><h2>{{ 'documents.addTitle' | t }}</h2></div>
          <p class="muted what">{{ 'documents.what' | t }}</p>
          @if (answer.reading.running) {
            <div class="row">
              <span class="badge running">{{ 'documents.reading' | t: answer.reading.document }}</span>
              <span>{{ answer.reading.of ? ('documents.progress' | t: answer.reading.done : answer.reading.of) : '' }}</span>
              <button type="button" class="secondary" (click)="stop()" [disabled]="!!call.busy()">{{ 'documents.stop' | t }}</button>
            </div>
          } @else if (answer.askFirst) {
            <p class="warning">{{ 'documents.remoteWarning' | t }}</p>
            <div class="row">
              <button type="button" (click)="allowRemote()" [disabled]="!!call.busy()">{{ 'documents.allowRemote' | t }}</button>
              <a routerLink="/model">{{ 'documents.chooseLocal' | t }}</a>
            </div>
          } @else {
            @if (!answer.siteAnalysed) {
              <p class="hint">{{ 'documents.analyseFirst' | t }} <a routerLink="/build">{{ 'documents.analyseWhere' | t }}</a></p>
            }
            @if (answer.smallModel) {
              <p class="hint small-model">{{ 'documents.smallModel' | t }} <a routerLink="/model">{{ 'nav.model' | t }}</a></p>
            }
            <div class="row">
              <button type="button" (click)="picker.click()" [disabled]="!!call.busy()">{{ 'documents.choose' | t }}</button>
              <span class="muted small">{{ 'documents.formats' | t }}</span>
            </div>
          }
          <input #picker type="file" accept=".txt,.md,.markdown,.html,.htm,.docx,.odt,.pdf,text/plain,text/markdown,text/html,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,application/vnd.oasis.opendocument.text" hidden
                 [attr.aria-label]="'documents.fileLabel' | t" (change)="read(picker)" />
          @if (answer.reading.note) {
            <p class="muted">{{ answer.reading.note }}</p>
          }
          <app-call-status [call]="call" />
        </section>
      }
    } @else if (document(); as document) {
      @if (state.answer(); as answer) {
        <section class="panel stack">
          <div class="detail-head">
            <h2>{{ document.name }}</h2>
            <span class="muted">{{ document.file }}</span>
          </div>
          <div class="detail-actions">
            @if (document.suite) {
              <a [routerLink]="['/suites', document.name]">{{ 'documents.suite' | t }}</a>
            }
            <app-delete-button [what]="'documents.deleteWhat' | t: document.name" [consequence]="'documents.deleteConsequence' | t"
                               [label]="'documents.forget' | t" [disabled]="!!call.busy()" (confirmed)="forget(document)" />
          </div>
            @if (answer.smallModel) {
              <p class="hint small-model">{{ 'documents.smallModel' | t }} <a routerLink="/model">{{ 'nav.model' | t }}</a></p>
            }
            @if (answer.reading.note && answer.reading.document === document.name) {
              <p class="muted reading-note">{{ answer.reading.note }}</p>
            }
            @if (document.partsUnread) {
              <p class="muted small unread">{{ 'documents.unread' | tn: document.partsUnread }}</p>
            }
            <div class="step stack-tight">
              <h4>{{ 'documents.stepTick' | t }}</h4>
              @if (toBuild(document).length > 1) {
                <label class="inline muted all">
                  <input type="checkbox" [checked]="allChosen(document)" (change)="chooseAll(document, $any($event.target).checked)"
                         [attr.aria-label]="'list.chooseAll' | t" [disabled]="!!call.busy()" />
                  {{ 'list.all' | t }}
                </label>
              }
              <ol class="proposals">
                @for (proposal of document.proposals; track $index) {
                  @if (isEditing(document, $index)) {
                  <li class="editing stack-tight">
                    <label class="stack-tight">
                      <span>{{ 'documents.editLabel' | t }} <span class="muted small">{{ 'documents.editHint' | t }}</span></span>
                      <textarea rows="5" [value]="draftText()" (input)="draftText.set($any($event.target).value)"></textarea>
                    </label>
                    <label class="row">
                      <span>{{ 'documents.after' | t }}</span>
                      <select (change)="draftAfter.set($any($event.target).value)" [attr.aria-label]="'documents.after' | t">
                        <option value="" [selected]="!draftAfter()">{{ 'documents.afterNone' | t }}</option>
                        @for (test of answer.continuable; track test) {
                          <option [value]="test" [selected]="test === draftAfter()">{{ test }}</option>
                        }
                      </select>
                    </label>
                    <div class="row">
                      <button type="button" (click)="save(document, $index)" [disabled]="!!call.busy() || !draftText().trim()">{{ 'documents.save' | t }}</button>
                      <button type="button" class="secondary" (click)="editing.set(null)" [disabled]="!!call.busy()">{{ 'documents.cancel' | t }}</button>
                    </div>
                  </li>
                  } @else {
                  <li class="row">
                    @if (proposal.built) {
                      <span class="badge passed">{{ 'documents.built' | t }}</span>
                    } @else {
                      <input type="checkbox" [checked]="proposal.chosen" [attr.aria-label]="'documents.chooseIt' | t: proposal.request"
                             (change)="choose(document, $index, $any($event.target).checked)" [disabled]="!!call.busy()" />
                    }
                    <span class="grow">
                      {{ proposal.request }}
                      @if (proposal.section) {
                        <span class="muted small">· {{ proposal.section }}</span>
                      }
                      @if (proposal.after) {
                        <span class="muted small after"> · {{ 'documents.afterTest' | t: proposal.after }}</span>
                      }
                    </span>
                    @if (proposal.built) {
                      <a [routerLink]="['/tests', proposal.test]">{{ proposal.test }}</a>
                    } @else {
                      <button type="button" class="link" (click)="startEditing(document, $index)" [disabled]="!!call.busy() || !!answer.reading.running"
                              [attr.aria-label]="'documents.editIt' | t: proposal.request">{{ 'documents.edit' | t }}</button>
                    }
                  </li>
                  }
                }
              </ol>
            </div>
            <div class="step stack-tight">
              <h4>{{ 'documents.stepBuild' | t }}</h4>
              @if (chosenLeft(document); as left) {
                <div class="row">
                  <button type="button" (click)="build(document)" [disabled]="!!call.busy() || !!answer.reading.running">{{ 'documents.buildChosen' | tn: left }}</button>
                  <span class="muted small grow">{{ 'documents.buildHint' | t }}</span>
                </div>
              } @else if (toBuild(document).length) {
                <p class="muted small">{{ 'documents.tickFirst' | t }}</p>
              } @else {
                <p class="muted small">{{ 'documents.allBuilt' | t }}</p>
              }
            </div>
          <app-call-status [call]="call" />
        </section>
      }
    } @else if (state.answer()) {
      <p class="panel">{{ 'documents.unknown' | t: name() }} <a routerLink="/documents">{{ 'documents.back' | t }}</a></p>
    }
  `,
  styles: `
    h4, .what {
      margin: 0;
    }
    .step > h4 {
      font-size: 1rem;
    }
    .warning {
      margin: 0;
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--error-text);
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
      gap: 0.35rem;
    }
    .small {
      font-size: 0.85rem;
    }
    .unread {
      margin: 0;
    }
    .editing {
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--accent);
    }
    .editing textarea {
      width: 100%;
    }
  `,
})
export class DocumentDetail {
  /** The document's name, from the address; "new" to add one. */
  readonly name = input<string>();
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly draft = inject(BuildDraftService);
  protected readonly selection = inject(SiteSelectionService);
  protected readonly state = inject(DocumentsState);
  protected readonly call = new ViewCall();
  protected readonly adding = computed(() => this.name() === 'new');
  protected readonly document = computed(() => this.state.documents().find((document) => document.name === this.name()));
  /** The proposal being edited, by its document and place; null for none. */
  protected readonly editing = signal<{ document: string; index: number } | null>(null);
  /** What the edit form holds: the actions, one per line, and the saved test the proposal starts after. */
  protected readonly draftText = signal('');
  protected readonly draftAfter = signal('');

  constructor() {
    // the document added, once read, is shown: its proposals are what the user came for
    let wasReading = false;
    effect(() => {
      const reading = this.state.answer()?.reading;
      const running = !!reading?.running;
      untracked(() => {
        const read = wasReading && !running && !!reading?.document && this.adding();
        wasReading = running;
        if (read && this.state.documents().some((document) => document.name === reading!.document)) {
          void this.router.navigate(['/documents', reading!.document]);
        }
      });
    });
  }

  /** The answer the server gave to a change: the list and the document shown both read it. */
  private show(answer: DocumentsAnswer): void {
    this.state.adopt(answer);
  }

  /** A file chosen: sent as it is, the server reading it; the picker emptied, so that the same file can be chosen again. */
  protected read(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.call.send('documents.sending', this.api.readDocument(this.selection.selectedId(), file), (answer) => this.show(answer));
  }

  protected stop(): void {
    this.call.send('documents.stopping', this.api.stopDocument(this.selection.selectedId()), (answer) => this.show(answer));
  }

  protected allowRemote(): void {
    this.call.send('documents.allowing', this.api.allowRemoteDocuments(this.selection.selectedId(), true), (answer) => this.show(answer));
  }

  /** A proposal chosen or no longer: the document's choice as it now stands is kept. */
  protected choose(document: DocumentTests, index: number, chosen: boolean): void {
    const places = document.proposals.map((proposal, place) => (place === index ? chosen : proposal.chosen) ? place : -1).filter((place) => place >= 0);
    this.call.send('documents.choosing', this.api.chooseProposals(this.selection.selectedId(), document.name, places), (answer) => this.show(answer));
  }

  /** The places of the proposals not built yet: those a tick can choose. */
  protected toBuild(document: DocumentTests): number[] {
    return document.proposals.map((proposal, place) => (proposal.built ? -1 : place)).filter((place) => place >= 0);
  }

  protected allChosen(document: DocumentTests): boolean {
    return this.toBuild(document).every((place) => document.proposals[place].chosen);
  }

  /** Every proposal not built yet chosen, or none; a built one stays as it is. */
  protected chooseAll(document: DocumentTests, chosen: boolean): void {
    const places = document.proposals.map((proposal, place) => ((proposal.built ? proposal.chosen : chosen) ? place : -1)).filter((place) => place >= 0);
    this.call.send('documents.choosing', this.api.chooseProposals(this.selection.selectedId(), document.name, places), (answer) => this.show(answer));
  }

  protected isEditing(document: DocumentTests, index: number): boolean {
    const editing = this.editing();
    return !!editing && editing.document === document.name && editing.index === index;
  }

  /** The edit form opened on a proposal: its actions one per line, as the user adds the missing ones. */
  protected startEditing(document: DocumentTests, index: number): void {
    const proposal = document.proposals[index];
    this.draftText.set(proposal.actions.join('\n'));
    this.draftAfter.set(proposal.after);
    this.editing.set({ document: document.name, index });
  }

  /** The edit kept: the request as typed — the server makes its lines actions —, then the test it starts after. */
  protected save(document: DocumentTests, index: number): void {
    const site = this.selection.selectedId();
    const request = this.draftText();
    const after = this.draftAfter();
    this.call.send(
      'documents.saving',
      this.api.editProposal(site, document.name, index, request).pipe(switchMap(() => this.api.proposalAfter(site, document.name, index, after))),
      (answer) => {
        this.show(answer);
        this.editing.set(null);
      },
    );
  }

  /** How many proposals are chosen and not built yet: those Build makes, one after the other. */
  protected chosenLeft(document: DocumentTests): number {
    return document.proposals.filter((proposal) => proposal.chosen && !proposal.built).length;
  }

  /** Build opened on the document: the server makes its first chosen test not built, and sends its request at once. */
  protected build(document: DocumentTests): void {
    this.draft.fromDocument.set(document.name);
    this.draft.chatMode.set('build');
    void this.router.navigate(['/build']);
  }

  protected forget(document: DocumentTests): void {
    this.call.send('documents.forgetting', this.api.deleteDocument(this.selection.selectedId(), document.name), (answer) => {
      this.show(answer);
      void this.router.navigate(['/documents']);
    });
  }
}
