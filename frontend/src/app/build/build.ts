import { Component, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TextPipe, TextsService } from '@jtools/web';
import { Observable, Subject, debounceTime, switchMap } from 'rxjs';
import { ApiService, BuildState, ChatMode, ChatOffer, DocumentQueue, Run, SavedTest, TestResult } from '../api.service';
import { ModelStateService } from '../model-state.service';
import { DeleteButton } from '../shared/delete-button';
import { DialogsService } from '../shared/dialogs.service';
import { SiteMapStatus } from '../shared/site-map-status';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { BuildDraftService } from './build-draft.service';
import { BUILD_RUN, OUTCOME } from '../shared/status-texts';
import { readAgainOnReturn, readAgainWhile } from '../shared/poll';
import { TextCountPipe } from '../shared/text-count';

/**
 * Build, on one screen: the web site, its login and its map; the test — chosen, or a new one named —; the
 * conversation, where the user says what the test should do or how to change its steps, and JTests says what it does
 * as it does it; the test's list of actions, which JTests builds alone, with Demo (in a browser window) and Test beside
 * it. Every button is one call to the server, which decides.
 */
@Component({
  selector: 'app-build',
  imports: [RouterLink, SiteMapStatus, DeleteButton, TextPipe, TextCountPipe],
  templateUrl: './build.html',
  styleUrl: './build.css',
})
export class Build {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly modelState = inject(ModelStateService);
  private readonly api = inject(ApiService);
  private readonly texts = inject(TextsService);
  protected readonly call = new ViewCall();
  protected readonly RUN: Record<string, string | undefined> = BUILD_RUN;
  protected readonly OUTCOME = OUTCOME;
  protected readonly value = valueOf;
  private readonly draft = inject(BuildDraftService);
  private readonly dialogs = inject(DialogsService);
  protected readonly chosen = this.draft.chosen;
  protected readonly newName = this.draft.newName;
  protected readonly message = this.draft.message;
  protected readonly playPause = this.draft.playPause;
  protected readonly chatMode = this.draft.chatMode;

  protected readonly state = signal<BuildState | undefined>(undefined);
  /** The site's tests, to choose from. */
  protected readonly tests = signal<SavedTest[]>([]);
  /** Why the new test's name cannot be used, as the server says; null when it can. */
  protected readonly nameRefusal = signal<string | null>(null);
  /** Where the test stands among those chosen from its document, to build the next one; null when no document proposed it. */
  protected readonly queue = signal<DocumentQueue | null>(null);
  /** The test's last run, when it ran the test as it is now: what the list marks on each action. */
  protected readonly run = signal<Run | null>(null);
  private readonly names = new Subject<string>();
  private readonly conversation = viewChild<ElementRef<HTMLElement>>('conversation');

  private readonly loaded = computed(() => !!this.state());
  /** The test chosen in the list, as the site lists it. */
  protected readonly chosenTest = computed(() => this.tests().find((test) => test.name === this.chosen()));
  /** A test JTests did not write as it is now: it has no list of actions, and only Test runs it. */
  protected readonly withoutPlan = computed(() => {
    const test = this.chosenTest();
    return !!test && !test.demoable;
  });
  /** The test the server works on, when it is the one chosen. */
  protected readonly onChosenTest = computed(() => {
    const state = this.state();
    return !!state && !!state.testName && state.testName === this.chosen() && state.site === this.selection.selectedId();
  });
  /** The new test the server works on, not saved yet: listed with the site's tests all the same. */
  protected readonly unsaved = computed(() => {
    const state = this.state();
    if (!state?.testName || state.site !== this.selection.selectedId()) return '';
    return this.tests().some((test) => test.name === state.testName) ? '' : state.testName;
  });
  /** The builder works on a message, or on those sent meanwhile: what changes the test waits. */
  protected readonly building = computed(() => !!this.state()?.working);
  /** The user shows the test what to do in the window: their actions come in as steps. */
  protected readonly showing = computed(() => !!this.state()?.showing);
  protected readonly demo = computed(() => this.state()?.demo ?? null);
  /** Why Demo cannot start now, as a text key the button's title shows; null when it can. */
  protected readonly demoWaits = computed(() => {
    if (this.building()) return 'build.demoWaitsWork';
    if (this.showing()) return 'build.demoWaitsShowing';
    if (!this.onChosenTest()) return 'build.demoWaitsTest';
    if (!this.state()?.steps?.length) return 'build.demoWaitsSteps';
    return null;
  });
  /** Each step's result in the test's last run, by step number. */
  protected readonly marks = computed(() => {
    const marks = new Map<number, string>();
    for (const result of this.run()?.results ?? []) if (result.step) marks.set(result.step, result.status);
    return marks;
  });
  /** Why each step failed in the test's last run, by step number. */
  protected readonly failures = computed(() => {
    const failures = new Map<number, string>();
    for (const result of this.run()?.results ?? []) if (result.step && result.summary) failures.set(result.step, this.briefly(result));
    return failures;
  });
  protected readonly running = computed(() => this.run()?.status === 'running');
  /** The number of the action selected in the list; null for none. */
  protected readonly selected = signal<number | null>(null);
  /** The step whose Delete was clicked, asking in the page whether to delete it: a browser's dialog can be blocked. */
  protected readonly deleting = signal<number | null>(null);
  /** Whether an action can be selected: at any time, but while a demo is on or a test runs. */
  protected readonly selectable = computed(() => !this.running() && !(this.demo() && !this.demo()!.over));
  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer');

  constructor() {
    // opened from a document's tests: the first chosen not built is made at once, else Build's state is read
    const fromDocument = this.draft.fromDocument();
    this.draft.fromDocument.set('');
    this.call.send(
      fromDocument ? 'build.startingFromDocument' : 'common.loading',
      fromDocument ? this.api.buildFromDocument(this.selection.selectedId(), fromDocument, '') : this.api.buildState(),
      (state) => this.show(state),
    );
    // the site's tests, listed for the site chosen in the work bar, once Build's state is known — and again once
    // File ▸ Import tests… brought some
    effect(() => {
      const site = this.selection.selectedId();
      this.dialogs.imported();
      if (site && this.loaded()) untracked(() => this.loadTests(site));
    });
    // a login just given sets JTests to work again on the message that waited for it: the state is read again
    let hadLogin: boolean | undefined;
    effect(() => {
      const loginSet = this.selection.site()?.loginSet;
      if (hadLogin === false && loginSet) untracked(() => this.api.buildState().subscribe((state) => this.show(state)));
      hadLogin = loginSet;
    });
    // the chat's lines are written by the server in the page's language: a language chosen in Settings reads them again
    let language: string | undefined;
    effect(() => {
      const now = this.texts.language();
      if (language && now !== language) untracked(() => this.api.buildState().subscribe((state) => this.show(state)));
      language = now;
    });
    // a refused call may have changed the state all the same: it is read again
    effect(() => {
      if (this.call.error()) untracked(() => this.api.buildState().subscribe((state) => this.adopt(state)));
    });
    // Build done with its work: the site's tests are listed again, a new test saved meanwhile no longer "new"
    let wasWorking = false;
    effect(() => {
      const working = !!this.state()?.working;
      if (wasWorking && !working) untracked(() => this.loadTests(this.selection.selectedId()));
      wasWorking = working;
    });
    // where the test stands among those chosen from its document: read again when the test changes, and when Build
    // has done its work on it — not while it polls
    let queueKey = '';
    effect(() => {
      const state = this.state();
      const key = state?.testName ? `${state.site}|${state.testName}|${state.working ? '…' : state.steps.length}` : '';
      if (key === queueKey) return;
      queueKey = key;
      if (!key) this.queue.set(null);
      else untracked(() => this.api.documentQueue(state!.site, state!.testName).subscribe({
        next: (queue) => this.queue.set(queue.document ? queue : null),
        error: () => this.queue.set(null),
      }));
    });
    // while JTests builds the test, plays its demo or takes the steps the user shows, the state is read again: the
    // conversation and the list grow
    readAgainWhile(
      () => {
        const state = this.state();
        return !!(state?.working || state?.demo?.playing || state?.showing);
      },
      () => this.api.buildState().subscribe((now) => this.show(now)),
      700,
    );
    // back on the page, the state is read again: a demo, a run or a test chosen elsewhere meanwhile is shown, and
    // Demo and Test are not left greyed by a state the server no longer has
    readAgainOnReturn(() => this.api.buildState().subscribe((now) => this.show(now)));
    // the conversation shows its last line
    effect(() => {
      const lines = this.state()?.chat.length;
      const list = this.conversation()?.nativeElement;
      if (list && lines) setTimeout(() => (list.scrollTop = list.scrollHeight));
    });
    // the marks of the last run, read again whenever the test changes: an older run's step 4 may be another step
    effect(() => {
      const state = this.state();
      const key = `${state?.testName}|${state?.testSource}`;
      if (state && this.onChosenTest()) untracked(() => this.loadRun(key));
    });
    // a run under way is followed until it ends
    readAgainWhile(
      () => this.run()?.status === 'running',
      () => {
        const run = this.run()!;
        this.api.run(run.site, run.id).subscribe((now) => this.run.set(now));
      },
      1000,
    );
    // the new test's name, checked by the server as it is typed
    this.names
      .pipe(debounceTime(250), switchMap((name) => this.api.nameRefusal(this.selection.selectedId(), name)))
      .subscribe((answer) => this.nameRefusal.set(answer.refusal));
  }

  /** A failure in brief, and what the browser was waiting for: the whole of it is in the run's report. */
  private briefly(result: TestResult): string {
    return result.waitingFor ? this.texts.t('build.failureWaiting', result.summary!, result.waitingFor) : result.summary!;
  }

  private loadTests(site: string): void {
    this.api.tests(site).subscribe({
      next: (tests) => {
        this.tests.set(tests);
        const state = this.state()!;
        // the server's test is this site's: it is the one chosen
        if (state.testName && state.site === site) {
          this.chosen.set(state.testName);
          return;
        }
        // a test written by hand chosen on this site: only Test runs it, the server has no test
        const chosen = tests.find((test) => test.name === this.chosen());
        if (chosen && !chosen.demoable && !state.testName) return;
        // another site: the test Build worked on there, when there is one
        this.chatCall('common.working', this.api.switchSite(site), (now) => {
          this.chosen.set(now.testName);
          this.run.set(null);
          this.selected.set(null);
        });
      },
      error: (error) => this.call.fail(error),
    });
  }

  private lastRunKey = '';

  private loadRun(key: string): void {
    if (key === this.lastRunKey && this.run()) return;
    this.lastRunKey = key;
    this.api.lastRun().subscribe({ next: (answer) => this.run.set(answer.run), error: () => this.run.set(null) });
  }

  /** Works on the test chosen in the list; one written by hand has no list of actions, and only Test runs it. */
  protected choose(name: string): void {
    this.chosen.set(name);
    this.selected.set(null);
    this.run.set(null);
    const test = this.tests().find((one) => one.name === name);
    this.chatCall('common.working', this.api.chooseTest(this.selection.selectedId(), test?.demoable ? name : ''));
  }

  protected typeName(name: string): void {
    this.newName.set(name);
    if (name.trim()) this.names.next(name.trim());
    else this.nameRefusal.set(null);
  }

  protected create(): void {
    const site = this.selection.selectedId();
    this.chatCall('build.creating', this.api.createTest(site, this.newName().trim()), (state) => {
      this.newName.set('');
      this.nameRefusal.set(null);
      this.chosen.set(state.testName);
      this.run.set(null);
    });
  }

  /** The site chosen, opened in a new tab of this browser. */
  protected openSite(): void {
    const url = this.selection.site()?.url;
    if (url) window.open(url, '_blank', 'noopener');
  }

  /** Opens the work bar's form for the site's login, at the top of the page. */
  protected giveLogin(): void {
    this.selection.loginOpen.set(true);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  /** Selects that action, or no action when it was selected. */
  protected select(number: number): void {
    if (!this.selectable()) return;
    this.deleting.set(null);
    this.selected.set(this.selected() === number ? null : number);
  }

  /** A step button's change of the selected action: the server does it, and says so in the chat as if it had been typed there. */
  private stepCall(request: Observable<BuildState>): void {
    this.chatCall('common.working', request, (state) => {
      if (!state.working) this.loadTests(this.selection.selectedId());
    });
  }

  protected renameSelected(number: number, caption: string): void {
    const now = prompt(this.texts.t('build.renamePrompt', number), caption);
    if (now === null || !now.trim() || now.trim() === caption) return;
    this.stepCall(this.api.renameStep(number, now.trim()));
  }

  protected moveSelected(number: number, up: boolean): void {
    this.selected.set(up ? number - 1 : number + 1);
    this.stepCall(up ? this.api.moveStep(number, number - 1, true) : this.api.moveStep(number, number + 1, false));
  }

  protected removeSelected(number: number): void {
    this.deleting.set(null);
    this.selected.set(null);
    this.stepCall(this.api.removeStep(number));
  }

  /** The test's login done by hand from now on: the test pauses there for a person to log in. */
  protected loginByHand(): void {
    if (!confirm(this.texts.t('build.byHandConfirm'))) return;
    this.stepCall(this.api.loginByHand());
  }

  /** The chat made ready to say what the selected action should do instead. */
  protected changeSelected(number: number): void {
    // a command the chat reads in either language, the step's new action typed after it
    this.message.set(this.texts.t('build.changeStep', number) + ' ');
    setTimeout(() => this.composer()?.nativeElement.focus());
  }

  /** Deletes the test chosen, once the user agreed in the page: its steps and its Java file. */
  protected deleteTest(): void {
    const name = this.chosen();
    if (!name) return;
    const site = this.selection.selectedId();
    this.call.send('build.deletingTest', this.api.deleteTest(site, name), () => {
      this.chosen.set('');
      this.run.set(null);
      this.api.buildState().subscribe((state) => this.show(state));
      this.loadTests(site);
    });
  }

  /** The message sent in the chat's mode: what the test should do or a change of its steps, or a question. */
  protected send(): void {
    const message = this.message().trim();
    if (!message) return;
    this.chatCall('common.working', this.api.say(message, this.chatMode()), (state) => {
      this.message.set('');
      if (!state.working) this.loadTests(this.selection.selectedId());
    });
  }

  /** The next test chosen from the test's document: made, and its request sent to Build at once. */
  protected buildNextFromDocument(): void {
    const queue = this.queue();
    const state = this.state();
    if (!queue?.document || !state) return;
    this.chatCall('build.startingFromDocument', this.api.buildFromDocument(this.selection.selectedId(), queue.document, state.testName), (now) => {
      this.chosen.set(now.testName);
      this.run.set(null);
      this.selected.set(null);
    });
  }

  /** A line's offer taken: the chat switched to its mode, then its text sent there, or put in the message box to read first. */
  protected takeOffer(offer: ChatOffer): void {
    this.chatMode.set(offer.mode);
    this.message.set(offer.text);
    if (offer.send) this.send();
    else this.composer()?.nativeElement.focus();
  }

  /**
   * Whether Send can be pressed: with no model chosen too — what the chat reads itself is done ("remove step 3",
   * "undo"), a question is answered by naming the guide's sections; the server says a model is needed where one is.
   */
  protected readonly canSend = computed(() => !this.call.busy() && this.onChosenTest() && !!this.message().trim());

  protected setChatMode(mode: ChatMode): void {
    this.chatMode.set(mode);
  }

  protected stopWork(): void {
    this.chatCall('common.working', this.api.stopWork());
  }

  protected confirmLoggedIn(): void {
    this.chatCall('common.working', this.api.confirmLoggedIn());
  }

  // In a browser window: Let me show you, and Demo

  /** "Let me show you": the site opened in a window, each action there a step of the test. */
  protected startShowing(): void {
    this.stepCall(this.api.startShowing());
  }

  /** "Done": the showing over, the test played again to see its steps work. */
  protected doneShowing(): void {
    this.stepCall(this.api.doneShowing());
  }

  protected startDemo(): void {
    this.chatCall('build.openingDemo', this.api.startDemo(this.playPause()));
  }

  protected demoNext(): void {
    this.chatCall('common.working', this.api.demoNext());
  }

  protected playAll(): void {
    this.chatCall('common.working', this.api.playDemo(this.playPause()));
  }

  protected pauseDemo(): void {
    this.chatCall('common.working', this.api.pauseDemo());
  }

  protected stopDemo(): void {
    this.chatCall('common.working', this.api.stopDemo());
  }

  // Test

  protected runTest(): void {
    this.call.send('tests.starting', this.api.startRun(this.selection.selectedId(), [this.chosen()], '', false), (run) => this.run.set(run));
  }

  private chatCall(doing: string, request: Observable<BuildState>, then?: (state: BuildState) => void): void {
    this.call.send(doing, request, (state) => {
      this.show(state);
      then?.(state);
    });
  }

  protected show(state: BuildState): void {
    this.state.set(state);
  }

  /** The state as the server has it after a refused call: a test it made meanwhile — a document's — is the one chosen. */
  private adopt(state: BuildState): void {
    this.show(state);
    if (state.testName && state.site === this.selection.selectedId()) this.chosen.set(state.testName);
  }
}
