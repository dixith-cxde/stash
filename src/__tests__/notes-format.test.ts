import { applyFormat, cleanPaste, smartEdit } from '@/features/notes/format';

describe('applyFormat', () => {
  it('puts the caret between empty bold markers', () => {
    expect(applyFormat('abc', { start: 3, end: 3 }, { wrap: ['**', '**'] })).toEqual({ text: 'abc****', selection: { start: 5, end: 5 } });
  });
  it('wraps a selection and keeps it selected', () => {
    expect(applyFormat('say hi now', { start: 4, end: 6 }, { wrap: ['_', '_'] })).toEqual({ text: 'say _hi_ now', selection: { start: 5, end: 7 } });
  });
  it('prefixes the current line and shifts the caret', () => {
    expect(applyFormat('one\ntwo', { start: 6, end: 6 }, { line: '## ' })).toEqual({ text: 'one\n## two', selection: { start: 9, end: 9 } });
    expect(applyFormat('\nx', { start: 0, end: 0 }, { line: '- ' })).toEqual({ text: '- \nx', selection: { start: 2, end: 2 } });
  });
});


const caret = (n: number) => ({ start: n, end: n });

describe('smartEdit: Enter in lists', () => {
  it('continues a bullet list', () => {
    expect(smartEdit('- milk', '- milk\n', caret(6))).toEqual({ text: '- milk\n- ', selection: caret(9) });
  });
  it('continues a checklist with an empty box', () => {
    expect(smartEdit('- [x] done', '- [x] done\n', caret(10))).toEqual({ text: '- [x] done\n- [ ] ', selection: caret(17) });
  });
  it('numbers the next item and keeps the indent', () => {
    expect(smartEdit('  3. c', '  3. c\n', caret(6))).toEqual({ text: '  3. c\n  4. ', selection: caret(12) });
  });
  it('continues a quote', () => {
    expect(smartEdit('> hi', '> hi\n', caret(4))).toEqual({ text: '> hi\n> ', selection: caret(7) });
  });
  it('ends the list on an empty item', () => {
    expect(smartEdit('- a\n- ', '- a\n- \n', caret(6))).toEqual({ text: '- a\n', selection: caret(4) });
  });
  it('leaves plain lines alone', () => {
    expect(smartEdit('hello', 'hello\n', caret(5))).toBeNull();
  });
  it('splits an item typed mid-line', () => {
    expect(smartEdit('- ab', '- a\nb', caret(3))).toEqual({ text: '- a\n- b', selection: caret(6) });
  });
});

describe('smartEdit: paste', () => {
  it('tidies pasted text', () => {
    expect(smartEdit('x', 'x• one\r\n• two', caret(1))).toEqual({ text: 'x- one\n- two', selection: caret(12) });
  });
  it('makes selected words a link when a URL is pasted over them', () => {
    expect(smartEdit('see docs now', 'see https://a.dev now', { start: 4, end: 8 })).toEqual({
      text: 'see [docs](https://a.dev) now',
      selection: caret(25),
    });
  });
  it('keeps clean pastes and normal typing as they are', () => {
    expect(smartEdit('a', 'a b c', caret(1))).toBeNull();
    expect(smartEdit('ab', 'abc', caret(2))).toBeNull();
  });
});

describe('cleanPaste', () => {
  it('drops zero-width and non-breaking spaces and extra blank lines', () => {
    expect(cleanPaste('a b​\n\n\n\nc')).toBe('a b\n\nc');
  });
});
