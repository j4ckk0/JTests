import { Component, computed, input } from '@angular/core';
import { TextPipe } from '@jtools/web';
import { TextCountPipe } from './text-count';

/** A text shown with its line numbers, with Copy and Download: a test's or a suite's Java, the page's DOM, a run's report. */
@Component({
  selector: 'app-code-view',
  imports: [TextPipe, TextCountPipe],
  template: `
    <div class="row bar">
      <span class="muted">{{ fileName() }} · {{ 'code.lines' | tn: lines().length }}</span>
      <span class="grow"></span>
      <button type="button" class="secondary" (click)="copy()">{{ 'code.copy' | t }}</button>
      <button type="button" class="secondary" (click)="download()">{{ 'code.download' | t }}</button>
    </div>
    <pre class="code"><code>@for (line of lines(); track $index) {<span class="number">{{ $index + 1 }}</span>{{ line }}
}</code></pre>
  `,
  styles: `
    .bar {
      margin-bottom: 0.5rem;
    }
    .number {
      display: inline-block;
      width: 2.5rem;
      margin-right: 0.75rem;
      text-align: right;
      color: var(--muted);
      user-select: none;
    }
  `,
})
export class CodeView {
  readonly source = input.required<string>();
  readonly fileName = input.required<string>();
  protected readonly lines = computed(() => this.source().replace(/\n$/, '').split('\n'));

  protected copy(): void {
    void navigator.clipboard?.writeText(this.source());
  }

  protected download(): void {
    const link = document.createElement('a');
    link.href = URL.createObjectURL(new Blob([this.source()], { type: typeOf(this.fileName()) }));
    link.download = this.fileName();
    link.click();
    URL.revokeObjectURL(link.href);
  }
}

/** The type a downloaded file is given, by its name: what the system opens it with. */
function typeOf(fileName: string): string {
  if (fileName.endsWith('.java')) return 'text/x-java';
  if (fileName.endsWith('.md')) return 'text/markdown';
  if (fileName.endsWith('.html')) return 'text/html';
  return 'text/plain';
}
