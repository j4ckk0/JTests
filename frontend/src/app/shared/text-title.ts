import { Injectable, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { TextsService } from '@jtools/web';

/**
 * The browser tab's title: a route's title is a key of the page's texts (app.routes.ts), shown as « Build · JTests »
 * in the page's language, and again when the language changes.
 */
@Injectable({ providedIn: 'root' })
export class TextTitleStrategy extends TitleStrategy {
  private readonly texts = inject(TextsService);
  private readonly title = inject(Title);
  private readonly key = signal<string | undefined>(undefined);

  constructor() {
    super();
    effect(() => {
      const key = this.key();
      if (key) this.title.setTitle(this.texts.t('title.page', this.texts.t(key)));
    });
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.key.set(this.buildTitle(snapshot));
  }
}
