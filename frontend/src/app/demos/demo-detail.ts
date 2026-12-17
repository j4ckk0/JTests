import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { TextPipe } from '@jtools/web';
import { ApiService, DemoMovie } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { DeleteButton } from '../shared/delete-button';
import { downloadFrom } from '../shared/download';
import { FfmpegPanel } from '../shared/ffmpeg-panel';
import { LocalTime } from '../shared/local-time';
import { ViewCall, valueOf } from '../shared/view-call';
import { SiteSelectionService } from '../site-selection.service';
import { DemosService } from './demos.service';

/** A format's name as the page shows it. */
export const FORMAT_NAMES: Record<string, string> = { gif: 'GIF', mp4: 'MP4', webm: 'WebM' };

export function megabytes(bytes: number): string {
  return (bytes / 1_000_000).toFixed(1);
}

export function kilobytes(bytes: number): string {
  return Math.max(1, Math.round(bytes / 1000)).toString();
}

/** A movie's address in the page: its name and format apart, /demos/OrderTea-demo-20261216-101500/gif. */
export function demoLink(fileName: string): string[] {
  const dot = fileName.lastIndexOf('.');
  return ['/demos', fileName.slice(0, dot), fileName.slice(dot + 1)];
}

/**
 * A demo's movie: played in the page, downloaded, deleted, and written again in another format by FFmpeg, which is
 * downloaded or chosen here too. "new": a test of the site chosen, opened in Build, whose Movie… films it.
 */
@Component({
  selector: 'app-demo-detail',
  imports: [NgTemplateOutlet, RouterLink, TextPipe, LocalTime, DeleteButton, FfmpegPanel],
  template: `
    @if (!name()) {
      <p class="panel muted">{{ 'demos.choose' | t }}</p>
      <ng-container *ngTemplateOutlet="ffmpegSection" />
    } @else if (name() === 'new') {
      <section class="panel stack">
        <h2>{{ 'demos.newTitle' | t }}</h2>
        <p class="muted">{{ 'demos.newWhat' | t }}</p>
        @if (!selection.site()) {
          <p>{{ 'demos.noSite' | t }} <a routerLink="/sites">{{ 'nav.sites' | t }}</a>.</p>
        } @else if (!playable().length) {
          <p>{{ 'demos.newNone' | t }} <a routerLink="/build">{{ 'nav.build' | t }}</a>.</p>
        } @else {
          <form class="row" (submit)="$event.preventDefault(); film()">
            <label class="grow">{{ 'demos.newTest' | t }}
              <select [value]="test()" (change)="test.set(value($event))">
                <option value="">{{ 'demos.newNoTest' | t }}</option>
                @for (one of playable(); track one.name) {
                  <option [value]="one.name">{{ one.name }}</option>
                }
              </select>
            </label>
            <button type="submit" [disabled]="!test() || !!call.busy()">{{ 'demos.newOpen' | t }}</button>
          </form>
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
          <span class="muted">{{ movie.when | localTime }} · {{ formats[movie.format] }} · {{ movie.size < 1000000 ? ('demos.sizeKb' | t: kilobytes(movie.size)) : ('demos.size' | t: megabytes(movie.size)) }}</span>
        </div>
        <div class="detail-actions">
          <button type="button" class="secondary" (click)="download(movie.fileName)">{{ 'demos.download' | t }}</button>
          @if (ofThisSite()) {
            <a [routerLink]="['/tests', movie.test]">{{ 'demos.openTest' | t }}</a>
          }
          <span class="grow"></span>
          <app-delete-button [what]="'delete.demo' | t: movie.fileName" [consequence]="'demos.deleteConsequence' | t"
            [disabled]="!!call.busy() || converting()" (confirmed)="delete(movie.fileName)" />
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
            <button type="submit" [disabled]="!target() || !!call.busy() || converting()">{{ 'demos.convert' | t }}</button>
          </form>
        } @else {
          <p class="muted">{{ 'demos.needsFfmpeg' | t }}</p>
        }
        <app-ffmpeg-panel (changed)="demos.load()" />
      </section>
    } @else if (demos.state()) {
      <p class="panel">{{ 'demos.notThere' | t: fileName() }}</p>
    }
    <!-- FFmpeg dealt with before any movie is chosen: a movie written as MP4 or WebM needs it -->
    <ng-template #ffmpegSection>
      <section class="panel stack convert" [attr.aria-label]="'demos.ffmpegTitle' | t">
        <h2>{{ 'demos.ffmpegTitle' | t }}</h2>
        <app-ffmpeg-panel (changed)="demos.load()" />
      </section>
    </ng-template>
  `,
  styles: `
    .movie {
      max-width: 100%;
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
  protected readonly formats = FORMAT_NAMES;
  protected readonly megabytes = megabytes;
  protected readonly kilobytes = kilobytes;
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

  constructor() {
    // another movie: nothing of the one before — its message, its format chosen
    effect(() => {
      this.fileName();
      untracked(() => {
        this.call.error.set(undefined);
        this.target.set('');
        this.test.set('');
      });
    });
  }

  protected readonly link = demoLink;

  protected download(name: string): void {
    downloadFrom(this.api.movieUrl(name), name);
  }

  protected delete(name: string): void {
    this.call.send('demos.deleting', this.api.deleteDemo(name), (state) => {
      this.demos.state.set(state);
      void this.router.navigate(['/demos']);
    });
  }

  protected convert(name: string): void {
    this.call.send('demos.starting', this.api.convertDemo(name, this.target()), (state) => this.demos.state.set(state));
  }

  /** Build, on the test chosen, its Movie… open: the demo is filmed there, where it plays. */
  protected film(): void {
    const name = this.test();
    this.call.send('demos.opening', this.api.chooseTest(this.selection.selectedId(), name), () => {
      this.draft.chosen.set(name);
      this.draft.movieAsked.set(true);
      void this.router.navigate(['/build']);
    });
  }
}
