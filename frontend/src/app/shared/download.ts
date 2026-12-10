import { HttpResponse } from '@angular/common/http';

/** Saves a file the server answered, under the name its Content-Disposition gives: an export of tests. */
export function saveDownload(response: HttpResponse<Blob>): void {
  if (!response.body) return;
  const name =
    /filename="([^"]+)"/.exec(response.headers.get('Content-Disposition') ?? '')?.[1] ?? 'download';
  const url = URL.createObjectURL(response.body);
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  // revoked a moment later: the browser starts the download after the click is handled
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * Downloads a file the server serves at that address, as a link would: the browser streams it to the disk, which a
 * file of hundreds of megabytes needs — a ready-to-run suite — rather than holding it in the page first.
 */
export function downloadFrom(url: string, name: string): void {
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
}

/** A file's or a blob's text, as UTF-8: a JTests file chosen to import, a refusal's JSON. */
export function readText(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(blob, 'utf-8');
  });
}
