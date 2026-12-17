import { Injectable, signal } from '@angular/core';
import { ChatMode } from '../api.service';

/**
 * What Build holds on the page only — the test chosen, the name of a new one and the message being typed, the
 * demo's pace — kept while the user visits the other views, until the page is reloaded; Tests' Open in Build and a
 * new demo in Demos set the test chosen. The test and the conversation are the server's.
 */
@Injectable({ providedIn: 'root' })
export class BuildDraftService {
  /** The test chosen in the list: one the server works on, or one written by hand, which is run, never built. */
  readonly chosen = signal('');
  readonly newName = signal('');
  readonly message = signal('');
  /** The pause before each step of a demo played to its end. */
  readonly playPause = signal(2000);
  /** What the chat's message is for: the test built, or a question answered. Kept for the session. */
  readonly chatMode = signal<ChatMode>('build');
  /** Movie… asked from the Demos view: its dialog opened when Build shows the test chosen there. */
  readonly movieAsked = signal(false);
}
