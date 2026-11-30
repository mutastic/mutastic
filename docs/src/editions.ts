// The site's editions (EDITIONS in edition-pages.mjs), and how a page in one finds its counterpart
// in another.
//
// Every page belongs to one edition by its path: under an edition's root (/rust/…) it's that
// edition's, the coding agents' pages and the concepts written once for every edition (the shared
// rows in edition-pages.mjs) are shared, and the rest is the home edition's. The sidebar shows one
// edition at a time (see route-editions.ts), and the switch at its top opens the same topic in
// another edition when there is one, or that edition's overview when there isn't. The table is
// read by edition-table.mjs, which the build's checks share.

import { EDITIONS } from './edition-pages.mjs';
import {
  editionOf as editionOfPath,
  homeOf,
  isShared as isSharedPath,
  switchLinks as linksFrom,
} from './edition-table.mjs';

/** An edition's id, `java`, or `shared` for a page every edition shares. */
export type Edition = string;

/** An edition as EDITIONS in edition-pages.mjs gives it: what the switch shows for it. */
export interface EditionInfo {
  id: string;
  label: string;
  sub: string;
  root: string;
}

/** Every edition, the home one first. */
export const editions: EditionInfo[] = EDITIONS;

/** The home edition's id: the one a page outside every other edition's root belongs to. */
export const home: string = homeOf().id;

/** A page's path under the site's base, without slashes at either end: `rust/concepts/ids`. */
export function pagePath(pathname: string, base: string): string {
  const root = base.endsWith('/') ? base : `${base}/`;
  const path = pathname.startsWith(root) ? pathname.slice(root.length) : pathname.replace(/^\//, '');
  return path.replace(/\/+$/, '').replace(/\.html$/, '');
}

/** Whether the page is one every edition shares: a coding agents' page or a shared concept. */
export function isShared(path: string): boolean {
  return isSharedPath(path);
}

export function editionOf(path: string): Edition {
  return editionOfPath(path);
}

export interface SwitchLink {
  href: string;
  /** Said when the edition has no page on this topic, so the switch opens its overview. */
  note?: string;
}

/** Where each side of the switch goes from this page, for the editions in this build. */
export function switchLinks(path: string, base: string, present: string[]): Record<string, SwitchLink> {
  return linksFrom(path, base, present);
}
