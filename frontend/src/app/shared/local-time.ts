import { Pipe, PipeTransform, inject } from '@angular/core';
import { TextsService } from '@jtools/web';

/**
 * A time the server says in UTC (ISO 8601), as this browser's clock reads it, written as the page's language writes
 * it: "12/6/26, 11:29:25 AM", "06/12/2026 11:29:25". Impure, so that it follows the language as it changes.
 */
@Pipe({ name: 'localTime', pure: false })
export class LocalTime implements PipeTransform {
  private readonly texts = inject(TextsService);

  transform(iso: string | null | undefined, style: 'full' | 'time' = 'full'): string {
    if (!iso) return '';
    const time = new Date(iso);
    if (Number.isNaN(time.getTime())) return iso;
    const language = this.texts.language() || undefined;
    return style === 'time'
      ? time.toLocaleTimeString(language)
      : time.toLocaleString(language, { dateStyle: 'short', timeStyle: 'medium' });
  }
}
