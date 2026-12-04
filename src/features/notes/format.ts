import { type ComponentRef, type RefObject, useEffect, useRef } from 'react';
import type { TextInput } from 'react-native';

export type Selection = { start: number; end: number };

/** A formatting action: wrap the selection in markers, or prefix the current line. */
export type MdFormat = { wrap?: [string, string]; line?: string };

/**
 * Applies a Markdown format to `text` at `sel`. Returns the new text and where the caret
 * should go: inside the markers (around the wrapped words, if any), or after a line prefix.
 */
export function applyFormat(text: string, sel: Selection, f: MdFormat): { text: string; selection: Selection } {
  const start = Math.max(0, Math.min(sel.start, sel.end, text.length));
  const end = Math.min(text.length, Math.max(sel.start, sel.end));
  if (f.wrap) {
    const [open, close] = f.wrap;
    const inner = text.slice(start, end);
    return {
      text: text.slice(0, start) + open + inner + close + text.slice(end),
      selection: { start: start + open.length, end: start + open.length + inner.length },
    };
  }
  if (f.line) {
    const lineStart = start === 0 ? 0 : text.lastIndexOf('\n', start - 1) + 1;
    return {
      text: text.slice(0, lineStart) + f.line + text.slice(lineStart),
      selection: { start: start + f.line.length, end: end + f.line.length },
    };
  }
  return { text, selection: { start, end } };
}

/**
 * Puts the caret where a programmatic edit wants it. Call the returned function right
 * before setting the new text; the caret moves once the input has the new value.
 */
export function useCaretAfterEdit(input: RefObject<ComponentRef<typeof TextInput> | null>, value: string) {
  const pending = useRef<Selection | null>(null);
  useEffect(() => {
    const s = pending.current;
    if (!s) return;
    pending.current = null;
    input.current?.setSelection(s.start, s.end);
  }, [value, input]);
  return (s: Selection) => {
    pending.current = s;
  };
}

// --- Typing helpers ------------------------------------------------------------------------

/** A change the editor makes on top of what was typed: the new text and where the caret goes. */
export type Edit = { text: string; selection: Selection };

const URL_ONLY = /^https?:\/\/\S+$/i;

/**
 * Tidies text pasted into a note: Windows line ends, non-breaking and zero-width spaces,
 * "•"-style bullets from web pages and documents (become Markdown "- "), and runs of blank
 * lines (at most one empty line between blocks).
 */
export function cleanPaste(s: string): string {
  return s
    .replace(/\r\n?/g, '\n')
    .replace(/[​-‍⁠﻿]/g, '')
    .replace(/[  ]/g, ' ')
    .replace(/^([ \t]*)[•◦▪▫●○■□‣⁃∙·]\s*/gm, '$1- ')
    .replace(/\n{3,}/g, '\n\n');
}

/** Where `next` differs from `prev`: the start, what was removed and what was inserted. */
function diff(prev: string, next: string, sel: Selection) {
  const delta = next.length - prev.length;
  const at = Math.min(sel.start, sel.end);
  const to = Math.max(sel.start, sel.end);
  // Most edits replace the selection (or insert at the caret): check that first, it is exact
  // even where a plain diff is ambiguous (Enter after an empty line).
  const insertedLen = to - at + delta;
  if (
    insertedLen >= 0 &&
    at <= prev.length &&
    next.slice(0, at) === prev.slice(0, at) &&
    next.slice(at + insertedLen) === prev.slice(to)
  ) {
    return { at, removed: prev.slice(at, to), inserted: next.slice(at, at + insertedLen) };
  }
  let p = 0;
  const min = Math.min(prev.length, next.length);
  while (p < min && prev[p] === next[p]) p++;
  let s = 0;
  while (s < min - p && prev[prev.length - 1 - s] === next[next.length - 1 - s]) s++;
  return { at: p, removed: prev.slice(p, prev.length - s), inserted: next.slice(p, next.length - s) };
}

/** List / quote marker at the start of a line: indent, marker as typed, and the next marker. */
const MARKER = /^([ \t]*)([-*+] \[[ xX]\] |[-*+] |(\d{1,9})([.)]) |> ?)/;

function nextMarker(m: RegExpExecArray): string {
  const [, indent, marker, num, delim] = m;
  if (num) return `${indent}${Number(num) + 1}${delim} `;
  if (/\[[ xX]\]/.test(marker)) return `${indent}${marker[0]} [ ] `;
  return indent + marker;
}

/**
 * What the editor should do about a change the user made (typing, paste, autocorrect), or
 * null to keep it as typed:
 * - Enter on a list, checklist, numbered or quote line starts the next item; Enter on an
 *   empty item ends the list instead.
 * - Pasted text is tidied (`cleanPaste`); pasting a lone link over selected words makes them
 *   a Markdown link.
 */
export function smartEdit(prev: string, next: string, sel: Selection): Edit | null {
  const { at, removed, inserted } = diff(prev, next, sel);

  if (inserted === '\n' && !removed) {
    const lineStart = at === 0 ? 0 : prev.lastIndexOf('\n', at - 1) + 1;
    const before = prev.slice(lineStart, at);
    const m = MARKER.exec(before);
    if (!m) return null;
    const lineEnd = prev.indexOf('\n', at);
    const after = prev.slice(at, lineEnd === -1 ? prev.length : lineEnd);
    if (!before.slice(m[0].length).trim() && !after.trim()) {
      // An empty item: Enter ends the list (the marker goes, the line stays empty).
      const text = prev.slice(0, lineStart) + prev.slice(at);
      return { text, selection: { start: lineStart, end: lineStart } };
    }
    const marker = nextMarker(m);
    const caret = at + 1 + marker.length;
    return { text: next.slice(0, at + 1) + marker + next.slice(at + 1), selection: { start: caret, end: caret } };
  }

  if (inserted.length > 1) {
    const trimmed = inserted.trim();
    if (removed && !removed.includes('\n') && !URL_ONLY.test(removed.trim()) && URL_ONLY.test(trimmed)) {
      const link = `[${removed}](${trimmed})`;
      const caret = at + link.length;
      return { text: next.slice(0, at) + link + next.slice(at + inserted.length), selection: { start: caret, end: caret } };
    }
    const cleaned = cleanPaste(inserted);
    if (cleaned !== inserted) {
      const caret = at + cleaned.length;
      return { text: next.slice(0, at) + cleaned + next.slice(at + inserted.length), selection: { start: caret, end: caret } };
    }
  }
  return null;
}
