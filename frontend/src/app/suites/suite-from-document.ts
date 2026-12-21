import { Component, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, DocumentTests, DocumentsAnswer } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { CallStatus } from '../shared/call-status';
import { DeleteButton } from '../shared/delete-button';
import { readAgainWhile } from '../shared/poll';
import { TextCountPipe } from '../shared/text-count';
import { ViewCall } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { SuitesState } from './suites';

/**
 * A suite from a document — a user manual, a specification, as a Word, Writer, PDF, text, Markdown or HTML file —: the
 * document read by the language model, with the site's map, which proposes the tests a tester would make of it; those
 * chosen built one by one in Build, each going into the document's suite as it is saved. The server decides all of it,
 * reading the file too; the page sends the file as it is, and shows.
 */
@Component({
  selector: 'app-suite-from-document',
  imports: [RouterLink, CallStatus, DeleteButton, TextPipe, TextCountPipe],
  template: `
    <section class="panel stack">
      <h2>{{ 'documents.title' | t }}</h2>
      <p class="muted">{{ 'documents.what' | t }}</p>
      @if (answer(); as answer) {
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
        @for (document of answer.documents; track document.name) {
          <article class="document stack">
            <div class="row">
              <h3 class="grow">{{ document.name }} <span class="muted small">{{ document.file }}</span></h3>
              @if (document.suite) {
                <a [routerLink]="['/suites', document.name]">{{ 'documents.suite' | t }}</a>
              }
              <app-delete-button [what]="'documents.deleteWhat' | t: document.name" [consequence]="'documents.deleteConsequence' | t"
                                 [label]="'documents.forget' | t" [disabled]="!!call.busy()" (confirmed)="forget(document)" />
            </div>
            @if (document.partsUnread) {
              <p class="muted small unread">{{ 'documents.unread' | tn: document.partsUnread }}</p>
            }
            @if (toBuild(document).length > 1) {
              <label class="inline muted all">
                <input type="checkbox" [checked]="allChosen(document)" (change)="chooseAll(document, $any($event.target).checked)"
                       [attr.aria-label]="'list.chooseAll' | t" [disabled]="!!call.busy()" />
                {{ 'list.all' | t }}
              </label>
            }
            <ol class="proposals">
              @for (proposal of document.proposals; track $index) {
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
                  </span>
                  @if (proposal.built) {
                    <a [routerLink]="['/tests', proposal.test]">{{ proposal.test }}</a>
                  } @else if (proposal.chosen) {
                    <button type="button" class="secondary" (click)="build(document, $index)" [disabled]="!!call.busy()">{{ 'documents.build' | t }}</button>
                  }
                </li>
              }
            </ol>
          </article>
        }
      }
      <app-call-status [call]="call" />
    </section>
  `,
  styles: `
    h2, h3 {
      margin: 0;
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
    .document {
      padding: 0.75rem;
      border: 1px solid var(--border);
      border-radius: 8px;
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
  `,
})
export class SuiteFromDocument {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly state = inject(SuitesState);
  private readonly draft = inject(BuildDraftService);
  protected readonly selection = inject(SiteSelectionService);
  protected readonly call = new ViewCall();
  protected readonly answer = signal<DocumentsAnswer | undefined>(undefined);

  constructor() {
    effect(() => {
      const site = this.selection.selectedId();
      untracked(() => {
        if (site) this.api.documents(site).subscribe((answer) => this.answer.set(answer));
      });
    });
    // while a document is read, how far the reading is is read again
    readAgainWhile(
      () => !!this.answer()?.reading.running,
      () => this.api.documents(this.selection.selectedId()).subscribe((answer) => this.answer.set(answer)),
      1500,
    );
  }

  /** A file chosen: sent as it is, the server reading it; the picker emptied, so that the same file can be chosen again. */
  protected read(picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.call.send('documents.sending', this.api.readDocument(this.selection.selectedId(), file), (answer) => this.answer.set(answer));
  }

  protected stop(): void {
    this.call.send('documents.stopping', this.api.stopDocument(this.selection.selectedId()), (answer) => this.answer.set(answer));
  }

  protected allowRemote(): void {
    this.call.send('documents.allowing', this.api.allowRemoteDocuments(this.selection.selectedId(), true), (answer) => this.answer.set(answer));
  }

  /** A proposal chosen or no longer: the document's choice as it now stands is kept. */
  protected choose(document: DocumentTests, index: number, chosen: boolean): void {
    const places = document.proposals.map((proposal, place) => (place === index ? chosen : proposal.chosen) ? place : -1).filter((place) => place >= 0);
    this.call.send('documents.choosing', this.api.chooseProposals(this.selection.selectedId(), document.name, places), (answer) => this.answer.set(answer));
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
    this.call.send('documents.choosing', this.api.chooseProposals(this.selection.selectedId(), document.name, places), (answer) => this.answer.set(answer));
  }

  /** Build is asked to make that proposal: a new test, its request put in Build's message box; the page goes there. */
  protected build(document: DocumentTests, index: number): void {
    this.call.send('documents.building', this.api.buildProposal(this.selection.selectedId(), document.name, index), (answer) => {
      // the test's name is the server's, given as it made the test
      const made = answer.documents.find((one) => one.name === document.name)?.proposals[index];
      if (made?.test) this.draft.chosen.set(made.test);
      this.draft.message.set(document.proposals[index].request);
      this.draft.chatMode.set('build');
      void this.router.navigate(['/build']);
    });
  }

  protected forget(document: DocumentTests): void {
    this.call.send('documents.forgetting', this.api.deleteDocument(this.selection.selectedId(), document.name), (answer) => {
      this.answer.set(answer);
      this.state.load(this.selection.selectedId());
    });
  }
}
