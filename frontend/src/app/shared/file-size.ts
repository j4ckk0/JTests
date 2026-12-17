import { Pipe, PipeTransform, inject } from '@angular/core';
import { TextsService } from '@jtools/web';

/** Megabytes alone, for a sentence that says "MB" itself: "Downloading FFmpeg: 12.0 of 58.7 MB". */
export function megabytes(bytes: number, decimals = 1): string {
  return (bytes / 1_000_000).toFixed(decimals);
}

/**
 * A size as a person reads it, in the page's language: 1.8 GB, 450 MB, 2.4 MB, 800 kB (« 1.8 Go »). A decimal only
 * where it tells something: below 10 MB, and in gigabytes.
 */
export function fileSize(texts: TextsService, bytes: number): string {
  if (bytes >= 1e9) return texts.t('size.gigabytes', (bytes / 1e9).toFixed(1));
  if (bytes >= 1e7) return texts.t('size.megabytes', Math.round(bytes / 1e6));
  if (bytes >= 1e6) return texts.t('size.megabytes', (bytes / 1e6).toFixed(1));
  return texts.t('size.kilobytes', Math.round(bytes / 1e3));
}

/** {@link fileSize} in a template: {{ movie.size | fileSize }}. Impure, as `t` is: the texts may come after. */
@Pipe({ name: 'fileSize', pure: false })
export class FileSizePipe implements PipeTransform {
  private readonly texts = inject(TextsService);

  transform(bytes: number): string {
    return fileSize(this.texts, bytes);
  }
}
