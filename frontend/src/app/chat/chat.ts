import { Component, computed, effect, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ApiService, ChatState, PageDom } from '../api.service';
import { CodeView } from '../shared/code-view';
import { ViewCall, valueOf } from '../shared/view-call';
import { WorkspaceService } from '../workspace.service';

/** A question about the page and the model's answer, kept in this view's conversation. */
interface PageAnswer {
  question: string;
  view: 'screenshot' | 'dom';
  answer: string;
}

type Mode = 'test' | 'screenshot' | 'dom';

/**
 * The chat that writes a test: the site opened in a browser JTests drives, logged in with the site's login; the
 * user's request; each step the model proposes, highlighted in that browser, done once the user says so; the checks
 * that make it a test; the test saved under a name. Questions about the page — from a screenshot or its DOM — join
 * the conversation too. Every button is one call to the server, which decides.
 */
@Component({
  selector: 'app-chat',
  imports: [RouterLink, CodeView],
  templateUrl: './chat.html',
  styleUrl: './chat.css',
})
export class Chat {
  protected readonly workspace = inject(WorkspaceService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  protected readonly value = valueOf;

  protected readonly state = signal<ChatState | undefined>(undefined);
  protected readonly mode = signal<Mode>('test');
  protected readonly message = signal('');
  protected readonly rejectReason = signal('');
  protected readonly testName = signal('');
  /** Do the steps one after the other, without asking, until the test is done or a step is refused. */
  protected readonly auto = signal(false);
  protected readonly answers = signal<PageAnswer[]>([]);
  protected readonly dom = signal<PageDom | undefined>(undefined);
  protected readonly replayPause = signal(1000);

  protected readonly connected = computed(() => !!this.state() && this.state()!.connection !== 'disconnected');
  protected readonly loggedIn = computed(() => this.state()?.connection === 'logged-in');
  /** Whether the chat's browser is on the site chosen in the work bar. */
  protected readonly onSelectedSite = computed(() => this.state()?.site === this.workspace.selectedId());

  constructor() {
    this.call.run('Loading…', this.api.chat(), (state) => this.show(state));
    // a refusal stops the steps done without asking: the user reads it first
    effect(() => {
      if (this.call.error()) this.auto.set(false);
    });
    // the name offered follows the request: offered once for each new request, then the user's to change
    let offered = '';
    effect(() => {
      const suggested = this.state()?.testName ?? '';
      if (suggested && suggested !== offered) {
        offered = suggested;
        this.testName.set(suggested);
      }
    });
  }

  protected connect(): void {
    this.call.run('Opening the site and logging in…', this.api.connect(this.workspace.selectedId()), (state) => {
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
        this.nextStep();
      });
    } else {
      this.call.run(mode === 'screenshot' ? 'The model is looking at a screenshot…' : 'The model is reading the DOM…',
        this.api.analyse(text, mode), (result) => {
          this.answers.update((answers) => [...answers, { question: text || 'Describe this page.', view: mode, answer: result.answer }]);
          this.message.set('');
        });
    }
  }

  protected nextStep(): void {
    this.chatCall('Asking the model for the next step…', this.api.nextStep(), (state) => {
      if (this.auto() && state.proposal) this.perform();
    });
  }

  protected perform(): void {
    this.chatCall('Doing the step…', this.api.performStep(), () => {
      if (this.auto()) this.nextStep();
    });
  }

  protected reject(): void {
    this.chatCall('…', this.api.rejectStep(this.rejectReason()), () => this.rejectReason.set(''));
  }

  protected replay(): void {
    this.chatCall('Replaying the steps…', this.api.replay(this.replayPause()));
  }

  protected save(): void {
    this.call.run('Saving and compiling the test…', this.api.saveTest(this.testName()), (test) =>
      void this.router.navigate(['/tests', test.name]),
    );
  }

  protected readDom(): void {
    this.call.run('Reading the DOM…', this.api.dom(), (dom) => this.dom.set(dom));
  }

  protected domText(dom: PageDom): string {
    return dom.frames.map((frame) => `<!-- ${frame.url} -->\n${frame.html}`).join('\n');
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

  private chatCall(doing: string, request: Observable<ChatState>, then?: (state: ChatState) => void): void {
    this.call.run(doing, request, (state) => {
      this.show(state);
      then?.(state);
    });
  }

  private show(state: ChatState): void {
    this.state.set(state);
  }
}
