import { Component, computed, effect, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ApiService, GuideState, SavedTest } from '../api.service';
import { CodeView } from '../shared/code-view';
import { ViewCall, valueOf } from '../shared/view-call';
import { ModelStateService } from '../model-state.service';
import { SiteSelectionService } from '../site-selection.service';
import { ChatDraftService } from './chat-draft.service';

/**
 * The chat that writes a test: the site opened in a browser JTests drives, logged in with the site's login; the
 * user's request; each step the model proposes, highlighted in that browser, done once the user says so; the checks
 * that make it a test; the test saved under a name. Questions about the page — from a screenshot or its DOM — join
 * the conversation too. Its Demo tab shows a saved test step by step in that browser; its Test tab runs one. Every
 * button is one call to the server, which decides.
 */
@Component({
  selector: 'app-chat',
  imports: [RouterLink, CodeView],
  templateUrl: './chat.html',
  styleUrl: './chat.css',
})
export class Chat {
  protected readonly selection = inject(SiteSelectionService);
  protected readonly modelState = inject(ModelStateService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;

  protected readonly state = signal<GuideState | undefined>(undefined);
  // what the user typed and read here, kept while they visit the other views
  private readonly draft = inject(ChatDraftService);
  protected readonly mode = this.draft.mode;
  protected readonly message = this.draft.message;
  protected readonly rejectReason = this.draft.rejectReason;
  protected readonly testName = this.draft.testName;
  protected readonly auto = this.draft.auto;
  protected readonly answers = this.draft.answers;
  protected readonly dom = this.draft.dom;
  protected readonly replayPause = this.draft.replayPause;
  protected readonly work = this.draft.work;
  protected readonly chosenTest = this.draft.chosenTest;
  protected readonly watchRun = this.draft.watchRun;
  /** The site's tests, for Demo and Test to choose from. */
  protected readonly tests = signal<SavedTest[]>([]);

  protected readonly connected = computed(() => !!this.state() && this.state()!.connection !== 'disconnected');
  protected readonly loggedIn = computed(() => this.state()?.connection === 'logged-in');
  /** Whether the chat's browser is on the site chosen in the work bar. */
  protected readonly onSelectedSite = computed(() => this.state()?.site === this.selection.selectedId());

  constructor() {
    this.call.send('Loading…', this.api.guideState(), (state) => this.show(state));
    // Demo and Test choose among the site's tests: listed whenever one of them is shown, for the site chosen
    effect(() => {
      const site = this.selection.selectedId();
      if (site && this.work() !== 'build') this.loadTests();
    });
    // a refusal stops the steps done without asking, the user reads it first; and the state is read again, which a
    // refused call may have changed (a login the page asked for, left to the user)
    effect(() => {
      if (this.call.error()) {
        this.auto.set(false);
        this.api.guideState().subscribe((state) => this.show(state));
      }
    });
    // the name offered follows the request: offered once for each new request, then the user's to change
    effect(() => {
      const suggested = this.state()?.testName ?? '';
      if (suggested && suggested !== this.draft.offeredName()) {
        this.draft.offeredName.set(suggested);
        this.testName.set(suggested);
      }
    });
  }

  /** Switches what the view is for; Demo and Test list the site's tests to choose from. */
  protected switchTo(work: 'build' | 'demo' | 'test'): void {
    this.work.set(work);
  }

  /** Why a test cannot be shown in Demo; empty when it can. */
  protected whyNoDemo(test: SavedTest): string {
    if (test.byHand) return 'written by hand';
    if (!test.hasPlan) return 'no plan kept';
    if (test.editedByHand) return 'edited by hand since';
    return '';
  }

  protected startDemo(): void {
    if (this.state()?.steps.length && !confirm('Start the demo? The steps of the test being built are dropped unless you saved it.')) return;
    this.chatCall('Opening the site for the demo…', this.api.startDemo(this.selection.selectedId(), this.chosenTest()));
  }

  protected demoNext(): void {
    this.chatCall('Doing the step…', this.api.demoNext());
  }

  protected stopDemo(): void {
    this.chatCall('…', this.api.stopDemo());
  }

  /** Runs the test chosen, as its JUnit test in a JVM of its own, and opens the run: a result for each step, the report. */
  protected runTest(): void {
    this.call.send('Starting the run…', this.api.startRun(this.selection.selectedId(), [this.chosenTest()], '', this.watchRun()), (run) =>
      void this.router.navigate(['/runs', run.id]),
    );
  }

  private loadTests(): void {
    const site = this.selection.selectedId();
    if (!site) return;
    this.api.tests(site).subscribe({
      next: (tests) => {
        this.tests.set(tests);
        // a test chosen on another site, or deleted since, is chosen no more
        if (!tests.some((test) => test.name === this.chosenTest())) this.chosenTest.set('');
      },
      error: (error) => this.call.fail(error),
    });
  }

  protected connect(): void {
    this.call.send('Opening the site and logging in…', this.api.connect(this.selection.selectedId()), (state) => {
      this.answers.set([]);
      this.dom.set(undefined);
      this.show(state);
    });
  }

  protected confirmLoggedIn(): void {
    this.chatCall('…', this.api.confirmLoggedIn());
  }

  protected disconnect(): void {
    this.chatCall('Closing the browser…', this.api.disconnect(), () => this.dom.set(undefined));
  }

  /** The composer's message: a request for a new test, or a question about the page. */
  protected send(): void {
    const text = this.message().trim();
    const mode = this.mode();
    if (mode === 'test') {
      if (!text) return;
      if (this.state()?.steps.length && !confirm('Start a new test? The steps of this one are dropped unless you saved it.')) return;
      this.chatCall('Starting…', this.api.startGuide(text), () => {
        this.message.set('');
        this.proposeNext();
      });
    } else {
      this.call.send(mode === 'screenshot' ? 'The model is looking at a screenshot…' : 'The model is reading the DOM…',
        this.api.analyse(text, mode), (result) => {
          this.answers.update((answers) => [...answers, { question: result.question, view: mode, answer: result.answer }]);
          this.message.set('');
        });
    }
  }

  protected proposeNext(): void {
    this.chatCall('Asking the model for the next step…', this.api.proposeNext(), (state) => {
      if (this.auto() && state.proposal) this.perform();
    });
  }

  /**
   * Does the step shown, or checks the expected result shown; then, without asking, the next step — and in any case
   * the expected result a step now waits for, which the model is asked for at once.
   */
  protected perform(): void {
    this.chatCall('Doing the step…', this.api.performProposal(), (state) => {
      if (this.auto() || (state.expecting && !state.proposal)) this.proposeNext();
    });
  }

  /** Keeps the last step without an expected result, then goes on when the steps are done without asking. */
  protected skipExpected(): void {
    this.chatCall('…', this.api.skipExpected(), () => {
      if (this.auto()) this.proposeNext();
    });
  }

  protected reject(): void {
    this.chatCall('…', this.api.rejectProposal(this.rejectReason()), () => this.rejectReason.set(''));
  }

  /** Clears the conversation for a new test, the browser kept open; asks first when there are steps not saved. */
  protected resetChat(): void {
    if (this.state()?.steps.length && !confirm('Clear the chat? The steps of this test are dropped unless you saved it.')) return;
    this.chatCall('Clearing the chat…', this.api.resetChat(), () => {
      this.answers.set([]);
      this.message.set('');
      this.rejectReason.set('');
      this.auto.set(false);
    });
  }

  protected replay(): void {
    this.chatCall('Replaying the steps…', this.api.replay(this.replayPause()));
  }

  protected save(): void {
    this.call.send('Saving and compiling the test…', this.api.saveGuide(this.testName()), (test) =>
      void this.router.navigate(['/tests', test.name]),
    );
  }

  protected readDom(): void {
    this.call.send('Reading the DOM…', this.api.dom(), (dom) => this.dom.set(dom));
  }

  protected placeholder(): string {
    switch (this.mode()) {
      case 'test':
        return 'What should the test do? “Create an order for 3 boxes of tea and check it is saved”';
      case 'screenshot':
        return 'A question about what the page shows (optional): “Is anything wrong on this form?”';
      default:
        return 'A question about the page’s DOM (optional): “Which fields have no label?”';
    }
  }

  private chatCall(doing: string, request: Observable<GuideState>, then?: (state: GuideState) => void): void {
    this.call.send(doing, request, (state) => {
      this.show(state);
      then?.(state);
    });
  }

  private show(state: GuideState): void {
    this.state.set(state);
  }
}
