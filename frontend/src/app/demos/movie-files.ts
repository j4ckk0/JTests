/** A format's name as the page shows it. */
export const FORMAT_NAMES: Record<string, string> = { gif: 'GIF', mp4: 'MP4', webm: 'WebM' };

/** A movie's address in the page: its name and format apart, /demos/OrderTea-demo-20261216-101500/gif. */
export function demoLink(fileName: string): string[] {
  const dot = fileName.lastIndexOf('.');
  return ['/demos', fileName.slice(0, dot), fileName.slice(dot + 1)];
}
