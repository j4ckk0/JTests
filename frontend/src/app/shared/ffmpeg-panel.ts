import { Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { ApiService, FfmpegState } from '../api.service';
import { CallStatus } from './call-status';
import { readAgainWhile } from './poll';
import { ViewCall, valueOf } from './view-call';

/**
 * The FFmpeg that writes and converts the demos' movies, as Build's Movie… and the Demos view show it: the one in
 * use, its download by JTests, one of this computer's chosen, where to get one. Read once shown, followed while it
 * downloads.
 */
@Component({
  selector: 'app-ffmpeg-panel',
  imports: [TextPipe, CallStatus],
  template: `
    @if (ffmpeg(); as ff) {
      <section class="ffmpeg stack-tight" [attr.aria-label]="'ffmpeg.title' | t">
        @if (ff.inUse; as used) {
          <p class="small">{{ SOURCE[used.source] | t: used.program }}</p>
          @if (!used.h264 && ff.formats.includes('mp4')) {
            <p class="muted small">{{ 'ffmpeg.noH264' | t }}</p>
          }
        } @else {
          <p class="muted small">{{ 'ffmpeg.none' | t }}</p>
        }
        @switch (ff.download.status) {
          @case ('downloading') {
            <p class="small" role="status">
              {{ 'ffmpeg.downloading' | t: megabytes(ff.download.done) : megabytes(ff.download.total) }}
              <button type="button" class="link" (click)="cancelDownload()">{{ 'ffmpeg.cancel' | t }}</button>
            </p>
          }
          @case ('unpacking') {
            <p class="small" role="status">{{ 'ffmpeg.unpacking' | t }}</p>
          }
          @case ('failed') {
            <p class="error small" role="alert">{{ ff.download.failure }}</p>
          }
        }
        <div class="row wrap">
          @if (ff.downloadSize !== null && ff.inUse?.source !== 'downloaded') {
            <button type="button" class="secondary" (click)="download()" [disabled]="downloading() || !!call.busy()"
              [title]="'ffmpeg.downloadTitle' | t">{{ 'ffmpeg.download' | t: megabytes(ff.downloadSize) }}</button>
          }
          <a [href]="ff.whereToGet" target="_blank" rel="noopener noreferrer">{{ 'ffmpeg.whereToGet' | t }}</a>
          <button type="button" class="link" (click)="pathAsked.set(true)">{{ 'ffmpeg.choose' | t }}</button>
          @if (ff.chosen) {
            <button type="button" class="link" (click)="choose('')" [disabled]="!!call.busy()">{{ 'ffmpeg.forget' | t }}</button>
          }
        </div>
        @if (pathAsked()) {
          <form class="row" (submit)="$event.preventDefault(); choose(path())">
            <input type="text" class="grow" [value]="path()" (input)="path.set(value($event))"
              [attr.aria-label]="'ffmpeg.pathLabel' | t" [placeholder]="'ffmpeg.pathLabel' | t" />
            <button type="submit" [disabled]="!path().trim() || !!call.busy()">{{ 'ffmpeg.use' | t }}</button>
          </form>
        }
        @if (ff.downloadSize !== null && ff.inUse?.source !== 'downloaded') {
          <p class="muted small">{{ 'ffmpeg.from' | t }} <a [href]="ff.buildPage" target="_blank" rel="noopener noreferrer">{{ ff.buildPage }}</a></p>
        }
        <app-call-status [call]="call" />
      </section>
    }
  `,
})
export class FfmpegPanel {
  /** The FFmpeg as it is each time it is read: what the view may write or convert with it. */
  readonly changed = output<FfmpegState>();
  private readonly api = inject(ApiService);
  protected readonly ffmpeg = signal<FfmpegState | null>(null);
  protected readonly call = new ViewCall();
  /** The field of an FFmpeg of this computer's, open, and its path. */
  protected readonly pathAsked = signal(false);
  protected readonly path = signal('');
  protected readonly downloading = computed(() => ['downloading', 'unpacking'].includes(this.ffmpeg()?.download.status ?? ''));
  protected readonly SOURCE: Record<string, string> = {
    chosen: 'ffmpeg.chosen',
    downloaded: 'ffmpeg.downloaded',
    path: 'ffmpeg.path',
  };
  protected readonly value = valueOf;

  /** Gone from the page: an answer that comes after is not passed on. */
  private gone = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.gone = true));
    this.api.ffmpeg().subscribe((ffmpeg) => this.show(ffmpeg));
    // the state itself is followed, a new one at each read: `downloading` stays true, and would be read again only once
    readAgainWhile(() => !!this.ffmpeg() && this.downloading(), () =>this.api.ffmpeg().subscribe((ffmpeg) => this.show(ffmpeg)), 700);
  }

  private show(ffmpeg: FfmpegState): void {
    if (this.gone) return;
    this.ffmpeg.set(ffmpeg);
    this.changed.emit(ffmpeg);
  }

  protected download(): void {
    this.call.send('ffmpeg.starting', this.api.downloadFfmpeg(), (ffmpeg) => this.show(ffmpeg));
  }

  protected cancelDownload(): void {
    this.call.send('common.working', this.api.cancelFfmpegDownload(), (ffmpeg) => this.show(ffmpeg));
  }

  /** The FFmpeg at the path given, once it answered as an FFmpeg does; "" goes back to the downloaded or the PATH's. */
  protected choose(path: string): void {
    this.call.send('ffmpeg.checking', this.api.chooseFfmpeg(path), (ffmpeg) => {
      this.show(ffmpeg);
      this.pathAsked.set(false);
    });
  }

  protected megabytes(bytes: number): string {
    return (bytes / 1_000_000).toFixed(1);
  }
}
