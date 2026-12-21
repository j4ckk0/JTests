import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { TextCountPipe } from '../shared/text-count';
import { ApiService, VariantOutcome, VariantsPlay } from '../api.service';
import { CallStatus } from '../shared/call-status';
import { readAgainWhile } from '../shared/poll';
import { ViewCall } from '../shared/view-call';

/** Each verdict's words and badge, as the server says it, for a limit value; another way reads as {@link ROUTE_VERDICT}. */
const VERDICT: Record<VariantOutcome['verdict'], { text: string; badge: string }> = {
  same: { text: 'variants.same', badge: 'passed' },
  differs: { text: 'variants.differs', badge: 'failed' },
  step_not_done: { text: 'variants.stepNotDone', badge: 'failed' },
  check_failed: { text: 'variants.checkFailed', badge: 'failed' },
  not_entered: { text: 'variants.notEntered', badge: '' },
  unsure: { text: 'variants.unsure', badge: '' },
  broke: { text: 'variants.broke', badge: 'failed' },
};

/** Another way to a step should be taken as the test: taken otherwise, it does not work. */
const ROUTE_VERDICT: Record<VariantOutcome['verdict'], { text: string; badge: string }> = {
  same: { text: 'variants.routeWorks', badge: 'passed' },
  differs: { text: 'variants.routeFails', badge: 'failed' },
  step_not_done: { text: 'variants.routeFails', badge: 'failed' },
  check_failed: { text: 'variants.routeFails', badge: 'failed' },
  not_entered: { text: 'variants.routeFails', badge: 'failed' },
  unsure: { text: 'variants.unsure', badge: '' },
  broke: { text: 'variants.routeFails', badge: 'failed' },
};

/** Random clicks should break nothing. */
const RANDOM_VERDICT: Record<VariantOutcome['verdict'], { text: string; badge: string }> = {
  ...ROUTE_VERDICT,
  same: { text: 'variants.nothingBroke', badge: 'passed' },
  broke: { text: 'variants.broke', badge: 'failed' },
  unsure: { text: 'variants.unsure', badge: '' },
};

/**
 * The monkey test of the test shown: its variants — each typing a limit value in one of its fields, going another way
 * to one of its steps, or clicking at random from a page it reaches — played out of sight, once the user let the site's variants send its forms; how the site took each; a variant kept as a test of its
 * own, with the check chosen where the site took it otherwise. The server decides all of it.
 */
@Component({
  selector: 'app-test-variants',
  imports: [CallStatus, TextPipe, TextCountPipe],
  template: `
    <section class="panel stack variants">
      <h2>{{ 'variants.heading' | t }}</h2>
      <p class="muted">{{ 'variants.what' | t }}</p>
      @if (play(); as play) {
        @if (!play.mayPlay) {
          <p class="warning">{{ 'variants.warning' | t }}</p>
          <div class="row">
            <button type="button" (click)="allowAndPlay()" [disabled]="!!call.busy()">{{ 'variants.allowAndPlay' | t }}</button>
          </div>
        } @else if (play.running) {
          <div class="row">
            <span class="badge running">{{ 'variants.running' | t }}</span>
            @if (!mine()) {
              <strong>{{ play.test }}</strong>
            }
            <span>{{ play.of ? ('variants.progress' | t: play.played : play.of) : ('variants.playingBase' | t) }}</span>
            <button type="button" class="secondary" (click)="stop()" [disabled]="!!call.busy()">{{ 'variants.stop' | t }}</button>
          </div>
        } @else {
          <div class="row">
            <button type="button" (click)="start()" [disabled]="!!call.busy()">{{ (mine() ? 'variants.playAgain' : 'variants.play') | t }}</button>
            <button type="button" class="link" (click)="forbid()" [disabled]="!!call.busy()">{{ 'variants.forbid' | t }}</button>
          </div>
        }
        @if (mine()) {
          @if (play.note) {
            <p class="muted">{{ play.note }}</p>
          }
          @if (!play.running && play.outcomes.length) {
            <p class="muted">{{ 'variants.found' | t: play.outcomes.length : differing() }}</p>
          }
          <ol class="outcomes">
            @for (outcome of play.outcomes; track outcome.name) {
              <li>
                <div class="row">
                  <span class="number">{{ outcome.step }}</span>
                  <span class="grow">{{ outcome.family === 'random' ? ('variants.walk' | tn: outcome.walk.length) : outcome.caption }}</span>
                  <span class="badge {{ outcome.errors.length ? 'failed' : verdict(outcome).badge }}">{{ verdict(outcome).text | t: outcome.at }}</span>
                </div>
                @if (outcome.walk.length) {
                  <ol class="seen muted walk">
                    @for (click of outcome.walk; track $index) {
                      <li>{{ click }}</li>
                    }
                  </ol>
                }
                @if (outcome.seen; as seen) {
                  @if (outcome.verdict !== 'same') {
                    <ul class="seen muted">
                      @if (seen.status) {
                        <li>{{ 'variants.status' | t: seen.status }}</li>
                      }
                      @for (text of seen.messages; track text) {
                        <li>{{ 'variants.message' | t: text }}</li>
                      }
                      @for (field of seen.invalidFields; track field) {
                        <li>{{ 'variants.invalid' | t: field }}</li>
                      }
                      @for (text of seen.dialogs; track text) {
                        <li>{{ 'variants.dialog' | t: text }}</li>
                      }
                    </ul>
                  }
                }
                @if (outcome.errors.length) {
                  <ul class="seen errors">
                    @for (error of outcome.errors; track error) {
                      <li>{{ 'variants.error' | t: error }}</li>
                    }
                  </ul>
                }
                @if (outcome.why) {
                  <p class="muted small">{{ outcome.why }}</p>
                }
                @if (outcome.verdict === 'same') {
                  <button type="button" class="secondary" (click)="keep(outcome, -1)" [disabled]="!!call.busy()">{{ 'variants.keep' | t }}</button>
                } @else if (outcome.checks.length && outcome.family === 'limit') {
                  <div class="checks">
                    @for (check of outcome.checks; track $index) {
                      <label class="inline">
                        <input type="radio" [name]="outcome.name" [checked]="chosen(outcome) === $index" (change)="choose(outcome, $index)" />
                        {{ check.caption }}
                      </label>
                    }
                    <button type="button" class="secondary" (click)="keep(outcome, chosen(outcome))" [disabled]="!!call.busy()">{{ 'variants.keep' | t }}</button>
                  </div>
                }
              </li>
            }
          </ol>
        }
      }
      <app-call-status [call]="call" />
      @if (kept(); as kept) {
        <p class="muted">{{ 'variants.kept' | t: kept }}</p>
      }
    </section>
  `,
  styles: `
    .variants {
      margin-top: 1rem;
    }
    .variants h2 {
      margin: 0;
    }
    .warning {
      margin: 0;
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--error-text);
    }
    .outcomes {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }
    .outcomes > li > button {
      align-self: flex-start;
      margin-left: 2rem;
    }
    .outcomes > li {
      padding: 0.5rem 0.75rem;
      border: 1px solid var(--border);
      border-radius: 8px;
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
    }
    .number {
      font-weight: 600;
      min-width: 1.4rem;
    }
    .seen {
      margin: 0;
      padding-left: 2rem;
    }
    .errors {
      color: var(--error-text);
    }
    .checks {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      align-items: flex-start;
      padding-left: 2rem;
    }
    .small {
      font-size: 0.85rem;
      margin: 0;
    }
  `,
})
export class TestVariants {
  readonly site = input.required<string>();
  readonly test = input.required<string>();
  /** A variant was kept as a test: the site's tests and suites changed. */
  readonly keptTest = output<string>();
  private readonly api = inject(ApiService);
  protected readonly call = new ViewCall();
  protected readonly play = signal<VariantsPlay | undefined>(undefined);
  /** The name of the last variant kept, for the page to say so. */
  protected readonly kept = signal('');
  /** The check chosen for each variant, by its name: the first that held, until another is chosen. */
  private readonly choices = signal<Record<string, number>>({});

  /** How the verdict reads: a limit's, or another way's. */
  protected verdict(outcome: VariantOutcome): { text: string; badge: string } {
    return (outcome.family === 'route' ? ROUTE_VERDICT : outcome.family === 'random' ? RANDOM_VERDICT : VERDICT)[outcome.verdict];
  }

  /** Whether the play shown is this test's: the site's last play may be another test's. */
  protected mine(): boolean {
    return this.play()?.test === this.test();
  }

  protected differing(): number {
    return this.play()?.outcomes.filter((outcome) => ['differs', 'step_not_done', 'check_failed'].includes(outcome.verdict)
      || (outcome.family === 'route' && outcome.verdict === 'not_entered') || outcome.verdict === 'broke' || outcome.errors.length).length ?? 0;
  }

  constructor() {
    effect(() => {
      const site = this.site();
      this.test();
      untracked(() => {
        this.kept.set('');
        this.api.variants(site).subscribe((play) => this.play.set(play));
      });
    });
    // while the variants play, how far they are is read again
    readAgainWhile(
      () => !!this.play()?.running,
      () => this.api.variants(this.site()).subscribe((play) => this.play.set(play)),
      1000,
    );
  }

  /** Asked once for the site: its variants may send its forms; then the test's are played. */
  protected allowAndPlay(): void {
    this.call.send('variants.allowing', this.api.allowVariants(this.site(), true), () => this.start());
  }

  protected forbid(): void {
    this.call.send('variants.forbidding', this.api.allowVariants(this.site(), false), (play) => this.play.set(play));
  }

  protected start(): void {
    this.kept.set('');
    this.call.send('variants.starting', this.api.playVariants(this.site(), this.test()), (play) => this.play.set(play));
  }

  protected stop(): void {
    this.call.send('variants.stopping', this.api.stopVariants(this.site()), (play) => this.play.set(play));
  }

  protected chosen(outcome: VariantOutcome): number {
    return this.choices()[outcome.name] ?? 0;
  }

  protected choose(outcome: VariantOutcome, check: number): void {
    this.choices.update((choices) => ({ ...choices, [outcome.name]: check }));
  }

  protected keep(outcome: VariantOutcome, check: number): void {
    this.call.send('variants.keeping', this.api.keepVariant(this.site(), outcome.name, check), (play) => {
      this.play.set(play);
      this.kept.set(outcome.name);
      this.keptTest.emit(outcome.name);
    });
  }
}
