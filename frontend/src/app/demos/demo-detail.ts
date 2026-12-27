import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Observable } from 'rxjs';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, BuildState, DemoMovie, FfmpegState } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { DeleteButton } from '../shared/delete-button';
import { downloadFrom } from '../shared/download';
import { FfmpegPanel } from '../shared/ffmpeg-panel';
import { FileSizePipe } from '../shared/file-size';
import { LocalTime } from '../shared/local-time';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { DemosService } from './demos.service';
import { FORMAT_NAMES, demoLink } from './movie-files';

/**
 * A demo's movie: played in the page, downloaded, deleted, and written again in another format by FFmpeg, which is
 * downloaded or chosen here too. "new": a test of the site chosen, played from its start in a browser window by
 * Build's session and filmed, in the format chosen; its movie, once written, opened here.
 */
@Component({
  selector: 'app-demo-detail',
  imports: [NgTemplateOutlet, RouterLink, TextPipe, LocalTime, DeleteButton, FfmpegPanel, FileSizePipe],
  template: `
    @if (!name()) {
      <p class="panel muted">{{ 'demos.choose' | t }}</p>
      <ng-container *ngTemplateOutlet="ffmpegSection" />
    } @else if (name() === 'new') {
      <section class="panel stack">
        <h2>{{ 'demos.newTitle' | t }}</h2>
        <p class="muted">{{ 'demos.newWhat' | t }}</p>
        @if (demos.filming() && demos.session(); as session) {
          <!-- the demo being filmed, wherever it was started: how far it is, and its end -->
          <div class="stack filming" role="status">
            <p class="row">
              <span class="badge error">● {{ 'demos.filming' | t }}</span>
              <span class="grow">
                @if (session.movie?.status === 'writing') {
                  {{ 'demos.writing' | t }}
                } @else {
                  {{ 'demos.filmingAt' | t: session.testName : session.demo?.current ?? 1 }}
                }
              </span>
              @if (session.movie?.status === 'filming') {
                <button type="button" class="secondary" (click)="stop()" [disabled]="!!call.busy()" [title]="'demos.stopTitle' | t">{{ 'demos.stop' | t }}</button>
              }
            </p>
            @if (session.movie?.status === 'filming') {
              @if (session.demo?.waiting) {
                <p class="warning">{{ session.demo?.waiting }}</p>
              }
              @if (session.connection === 'login-by-hand') {
                <p class="row">
                  <span class="grow">{{ 'demos.logInByHand' | t }}</span>
                  <button type="button" (click)="loggedIn()" [disabled]="!!call.busy()">{{ 'demos.loggedIn' | t }}</button>
                </p>
              } @else if (session.demo && !session.demo.playing && !session.demo.over) {
                <p class="row">
                  <span class="grow"></span>
                  <button type="button" (click)="playAll()" [disabled]="!!call.busy() || session.connection !== 'logged-in'">{{ 'demos.playAll' | t }}</button>
                </p>
              } @else {
                <p class="warning">{{ 'demos.handsOff' | t }}</p>
              }
            }
          </div>
        } @else if (!selection.site()) {
          <p>{{ 'demos.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
        } @else if (!playable().length) {
          <p>{{ 'demos.newNone' | t }} <a routerLink="/build">{{ 'nav.build' | t }}</a>.</p>
        } @else {
          <form class="stack" (submit)="$event.preventDefault(); film()">
            <label>{{ 'demos.newTest' | t }}
              <select [value]="test()" (change)="test.set(value($event))">
                <option value="">{{ 'demos.newNoTest' | t }}</option>
                @for (one of playable(); track one.name) {
                  <option [value]="one.name">{{ one.name }}</option>
                }
              </select>
            </label>
            <fieldset class="choices">
              <legend>{{ 'demos.newFormat' | t }}</legend>
              @for (one of movieChoices; track one.format) {
                <label class="inline">
                  <input type="radio" name="movie-format" [value]="one.format" [checked]="movieFormat() === one.format"
                    [disabled]="!writable().includes(one.format)" (change)="movieFormat.set(one.format)" />
                  <span><strong>{{ formats[one.format] }}</strong> <span class="muted">{{ one.what | t }}</span></span>
                </label>
              }
            </fieldset>
            <label>{{ 'demos.pauseBefore' | t }}
              <select (change)="pause.set(+value($event))">
                @for (ms of pauses; track ms) {
                  <option [value]="ms" [selected]="pause() === ms">{{ ms / 1000 }} s</option>
                }
              </select>
            </label>
            <p class="warning small">{{ 'demos.privacy' | t }}</p>
            <div class="row">
              <span class="grow"></span>
              <button type="submit" [disabled]="!test() || !!call.busy()">{{ 'demos.film' | t }}</button>
            </div>
          </form>
        }
        @if (demos.session()?.movie; as failed) {
          @if (failed.status === 'failed') {
            <p class="row">
              <span class="error grow" role="alert">{{ failed.failure }}</span>
              <button type="button" class="link" (click)="forgetFailure()" [disabled]="!!call.busy()">{{ 'common.close' | t }}</button>
            </p>
          }
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
      </section>
      <ng-container *ngTemplateOutlet="ffmpegSection" />
    } @else if (movie(); as movie) {
      <section class="panel stack">
        <div class="detail-head">
          <h2>{{ movie.test }}</h2>
          <span class="muted">{{ movie.when | localTime }} · {{ formats[movie.format] }} · {{ movie.size | fileSize }}</span>
        </div>
        <div class="detail-actions">
          <button type="button" class="secondary" (click)="download(movie.fileName)">{{ 'demos.download' | t }}</button>
          @if (ofThisSite()) {
            <a [routerLink]="['/tests', movie.test]">{{ 'demos.openTest' | t }}</a>
          }
          <span class="grow"></span>
          <app-delete-button [what]="'delete.demo' | t: movie.fileName" [consequence]="'demos.deleteConsequence' | t"
            [disabled]="!!call.busy() || !!convertCall.busy() || converting()" (confirmed)="delete(movie.fileName)" />
        </div>
        @if (movie.format === 'gif') {
          <img class="movie" [src]="api.demoFileUrl(movie.fileName)" [alt]="'demos.movieAlt' | t: movie.test" />
        } @else if (unplayable() === movie.fileName) {
          <p class="warning">{{ 'demos.cannotPlay' | t }}</p>
        } @else {
          <video class="movie" controls preload="metadata" [src]="api.demoFileUrl(movie.fileName)" (error)="unplayable.set(movie.fileName)"
            [attr.aria-label]="'demos.movieAlt' | t: movie.test"></video>
        }
        @if (call.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
      </section>
      <section class="panel stack convert" [attr.aria-label]="'demos.convertTitle' | t">
        <h2>{{ 'demos.convertTitle' | t }}</h2>
        @if (targets().length) {
          <form class="row wrap" (submit)="$event.preventDefault(); convert(movie.fileName)">
            <fieldset class="choices">
              <legend>{{ 'demos.convertTo' | t }}</legend>
              @for (format of targets(); track format) {
                <label class="inline">
                  <input type="radio" name="convert-format" [value]="format" [checked]="target() === format" (change)="target.set(format)" />
                  {{ formats[format] }}
                </label>
              }
            </fieldset>
            <button type="submit" [disabled]="!target() || !!call.busy() || !!convertCall.busy() || converting()">{{ 'demos.convert' | t }}</button>
          </form>
        } @else {
          <p class="muted">{{ 'demos.needsFfmpeg' | t }}</p>
        }
        <!-- the conversion's own news, under the form that asked for it: refused, under way, done, failed -->
        @if (convertCall.error(); as error) {
          <p class="error" role="alert">{{ error }}</p>
        }
        @if (conversion(); as conversion) {
          @switch (conversion.status) {
            @case ('converting') {
              <p class="busy" role="status">{{ 'demos.converting' | t: conversion.to }}</p>
            }
            @case ('done') {
              <p role="status">{{ 'demos.converted' | t }} <a [routerLink]="link(conversion.to)">{{ conversion.to }}</a></p>
            }
            @case ('failed') {
              <p class="error" role="alert">{{ conversion.failure }}</p>
            }
          }
        }
        <app-ffmpeg-panel (changed)="ffmpegRead($event)" />
      </section>
    } @else if (demos.state()) {
      <p class="panel">{{ 'demos.notThere' | t: fileName() }}</p>
    }
    <!-- FFmpeg dealt with before any movie is chosen: a movie written as MP4 or WebM needs it -->
    <ng-template #ffmpegSection>
      <section class="panel stack convert" [attr.aria-label]="'demos.ffmpegTitle' | t">
        <h2>{{ 'demos.ffmpegTitle' | t }}</h2>
        <app-ffmpeg-panel (changed)="ffmpegRead($event)" />
      </section>
    </ng-template>
  `,
  styles: `
    /* the movie kept to part of the window: the conversion beneath it stays in sight, the movie in its proportions */
    .movie {
      display: block;
      width: auto;
      height: auto;
      max-width: 100%;
      max-height: 45vh;
      object-fit: contain;
      border: 1px solid var(--border);
      border-radius: 6px;
    }
    .convert {
      margin-top: 1rem;
    }
    .convert h2 {
      margin: 0;
    }
  `,
})
export class DemoDetail {
  /** The movie's file name and format apart, as the route gives them; "new" for a new demo; none, nothing chosen. */
  readonly name = input<string>();
  readonly format = input<string>();
  /** The movie's file: its name and format joined. */
  protected readonly fileName = computed(() => (this.format() ? this.name() + '.' + this.format() : this.name()));
  protected readonly api = inject(ApiService);
  protected readonly demos = inject(DemosService);
  protected readonly selection = inject(SiteSelectionService);
  private readonly draft = inject(BuildDraftService);
  private readonly router = inject(Router);
  protected readonly call = new ViewCall();
  /** The conversion asked: its refusal said in its own panel. */
  protected readonly convertCall = new ViewCall();
  protected readonly formats = FORMAT_NAMES;
  protected readonly value = valueOf;
  protected readonly movie = computed<DemoMovie | undefined>(() => this.demos.state()?.movies.find((one) => one.fileName === this.fileName()));
  protected readonly ofThisSite = computed(() => this.demos.tests().some((test) => test.name === this.movie()?.test));
  /** The site's tests a demo plays: a plan kept, and still describing its file. */
  protected readonly playable = computed(() => this.demos.tests().filter((test) => test.demoable));
  /** The conversion of this movie, from it or to it. */
  protected readonly conversion = computed(() => {
    const conversion = this.demos.state()?.conversion;
    return conversion && (conversion.from === this.fileName() || conversion.to === this.fileName()) ? conversion : null;
  });
  protected readonly converting = computed(() => this.demos.state()?.conversion?.status === 'converting');
  /** What the movie may be converted to: the FFmpeg's formats, its own aside. */
  protected readonly targets = computed(() => (this.demos.state()?.conversions ?? []).filter((format) => format !== this.movie()?.format));
  protected readonly target = signal('');
  /** The movie the browser could not play: an MP4 without H.264. */
  protected readonly unplayable = signal('');
  protected readonly test = signal('');
  /** The formats a new demo's movie may be written as: a GIF always, MP4 and WebM when the FFmpeg in use writes them. */
  protected readonly writable = signal<string[]>(['gif']);
  protected readonly movieFormat = signal('gif');
  protected readonly movieChoices = [
    { format: 'gif', what: 'demos.gifWhat' },
    { format: 'mp4', what: 'demos.mp4What' },
    { format: 'webm', what: 'demos.webmWhat' },
  ];
  /** The pause before each step, shared with Build's Demo: the demo's pace. */
  protected readonly pause = this.draft.playPause;
  protected readonly pauses = [1000, 2000, 4000, 6000, 10000];

  constructor() {
    // another movie: nothing of the one before — its message, its format chosen
    effect(() => {
      this.fileName();
      untracked(() => {
        this.call.error.set(undefined);
        this.convertCall.error.set(undefined);
        this.target.set('');
        this.test.set('');
      });
    });
    // the movie of a demo filmed from here written: it is opened, as the new demo's page said it would be
    effect(() => {
      const written = this.demos.written();
      if (!written) return;
      untracked(() => {
        this.demos.written.set('');
        if (this.name() === 'new') void this.router.navigate(this.link(written));
      });
    });
  }

  protected readonly link = demoLink;

  protected download(name: string): void {
    downloadFrom(this.api.demoFileUrl(name, true), name);
  }

  protected delete(name: string): void {
    this.call.send('demos.deleting', this.api.deleteDemo(name), (state) => {
      this.demos.state.set(state);
      void this.router.navigate(['/demos']);
    });
  }

  protected convert(name: string): void {
    this.convertCall.send('demos.starting', this.api.convertDemo(name, this.target()), (state) => this.demos.state.set(state));
  }

  /** The FFmpeg as it is now: what a movie may be converted to, and written as; a format it no longer writes goes back to GIF. */
  protected ffmpegRead(ffmpeg: FfmpegState): void {
    this.demos.load();
    this.writable.set(ffmpeg.formats);
    if (!ffmpeg.formats.includes(this.movieFormat())) this.movieFormat.set('gif');
  }

  /**
   * The test chosen made Build's, then played from its start in a browser window and filmed: its movie written into
   * the exports folder once the demo ends, and opened here.
   */
  protected film(): void {
    const name = this.test();
    this.call.send('demos.opening', this.api.chooseTest(this.selection.selectedId(), name), () => {
      this.draft.chosen.set(name);
      this.call.send('demos.filmStarting', this.api.startDemo(this.pause(), this.movieFormat()), (state) => this.demos.showSession(state));
    });
  }

  /** The demo ended where it is: its movie keeps what was filmed, and is written. */
  protected stop(): void {
    this.session(this.api.stopDemo());
  }

  /** The login done by hand in the window: the demo may go on. */
  protected loggedIn(): void {
    this.session(this.api.confirmLoggedIn());
  }

  protected playAll(): void {
    this.session(this.api.playDemo(this.pause()));
  }

  /** The movie that could not be written put away. */
  protected forgetFailure(): void {
    this.session(this.api.forgetMovie());
  }

  private session(request: Observable<BuildState>): void {
    this.call.send('common.working', request, (state) => this.demos.showSession(state));
  }
}
