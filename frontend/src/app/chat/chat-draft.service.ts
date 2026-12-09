import { Injectable, signal } from '@angular/core';

/**
 * What the chat holds on the page only — the test chosen, the name of a new one and the message being typed, the
 * demo's pace — kept while the user visits the other views, until the page is reloaded. The test and the
 * conversation are the server's.
 */
@Injectable({ providedIn: 'root' })
export class ChatDraftService {
  /** The test chosen in the list: one the server works on, or one written by hand, which only Test runs. */
  readonly chosen = signal('');
  readonly newName = signal('');
  readonly message = signal('');
  /** The pause before each step of a demo played to its end. */
  readonly playPause = signal(4000);
}
