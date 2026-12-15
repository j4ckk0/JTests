import { Provider, signal } from '@angular/core';
import { TextsService } from '@jtools/web';
import english from '../../../api/src/main/resources/org/jtools/jtests/api/texts.properties';

/**
 * The page's texts as the server sends them in English, read from the catalogue itself: the specs check the words
 * people read, and a key missing from the catalogue shows as the key, which no spec expects.
 */
export function englishTexts(): Provider {
  const entries = parse(english);
  const t = (key: string, ...args: unknown[]): string => {
    let text = entries[key];
    if (text === undefined) return key;
    args.forEach((arg, i) => (text = text.split(`{${i}}`).join(String(arg))));
    return text;
  };
  const texts: Partial<TextsService> = {
    language: signal('en'),
    loaded: signal(true),
    load: () => undefined,
    t,
    tn: (key: string, n: number, ...args: unknown[]) => t(key + (n === 1 ? '.one' : '.other'), n, ...args),
  };
  return { provide: TextsService, useValue: texts };
}

/** A .properties file's entries: key=value lines, # comments, \n \t \uXXXX and \x escapes (no continued lines). */
function parse(text: string): Record<string, string> {
  const entries: Record<string, string> = {};
  for (const line of text.split(/\r?\n/)) {
    const trimmed = line.trimStart();
    if (!trimmed || trimmed.startsWith('#') || trimmed.startsWith('!')) continue;
    const separator = trimmed.search(/[=:]/);
    if (separator < 0) continue;
    const key = trimmed.slice(0, separator).trim();
    entries[key] = trimmed
      .slice(separator + 1)
      .trimStart()
      .replace(/\\(u[0-9a-fA-F]{4}|.)/g, (_, escaped: string) =>
        escaped.length === 5 ? String.fromCharCode(parseInt(escaped.slice(1), 16)) : escaped === 'n' ? '\n' : escaped === 't' ? '\t' : escaped,
      );
  }
  return entries;
}
