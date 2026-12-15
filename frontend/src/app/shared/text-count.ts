import { Pipe, PipeTransform, inject } from '@angular/core';
import { TextsService } from '@jtools/web';

/**
 * A count's text in a template, `{{ 'code.lines' | tn: lines.length }}`: `key.one` or `key.other` by the language's
 * rule (French says one for 0 and 1), the count as `{0}`, further values as `{1}`…. Impure, as `| t` is: it follows
 * the language as it changes.
 */
@Pipe({ name: 'tn', pure: false })
export class TextCountPipe implements PipeTransform {
  private readonly texts = inject(TextsService);

  transform(key: string, n: number, ...args: unknown[]): string {
    return this.texts.tn(key, n, ...args);
  }
}
