import { Pipe, PipeTransform } from '@angular/core';

/** A time the server says in UTC (ISO 8601), as this browser's clock reads it: "06/12/2026, 11:29:25". */
@Pipe({ name: 'localTime' })
export class LocalTime implements PipeTransform {
  transform(iso: string | null | undefined, style: 'full' | 'time' = 'full'): string {
    if (!iso) return '';
    const time = new Date(iso);
    if (Number.isNaN(time.getTime())) return iso;
    return style === 'time' ? time.toLocaleTimeString() : time.toLocaleString(undefined, { dateStyle: 'short', timeStyle: 'medium' });
  }
}
