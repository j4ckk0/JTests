import { Injectable, signal } from '@angular/core';
import { PageDom } from '../api.service';

/** A question about the page and the model's answer, kept in the chat's conversation. */
export interface PageAnswer {
  question: string;
  view: 'screenshot' | 'dom';
  answer: string;
}

export type ChatMode = 'test' | 'screenshot' | 'dom';

/** What the chat view is for: building a test, showing one, or running one. */
export type WorkMode = 'build' | 'demo' | 'test';

/**
 * What the chat holds on the page only — the tab shown and the test chosen in it, the message being typed, the
 * questions about the page and their answers, the test's name as the user changed it, the DOM read — kept while the
 * user visits the other views, until the page is reloaded. The guide itself is the server's.
 */
@Injectable({ providedIn: 'root' })
export class ChatDraftService {
  readonly work = signal<WorkMode>('build');
  /** The test chosen in Demo or Test. */
  readonly chosenTest = signal('');
  readonly watchRun = signal(false);
  readonly mode = signal<ChatMode>('test');
  readonly message = signal('');
  readonly rejectReason = signal('');
  readonly testName = signal('');
  /** The name last offered for the request: offered once, then the user's to change. */
  readonly offeredName = signal('');
  /** Do the steps one after the other, without asking, until the test is done or a step is refused. */
  readonly auto = signal(false);
  readonly answers = signal<PageAnswer[]>([]);
  readonly dom = signal<PageDom | undefined>(undefined);
  readonly replayPause = signal(1000);
}
