// YouTube's on-screen keyboards: the plain one (More languages: a to g with Delete as YouTube's backspace icon, then
// the caller's letters, then Space, as wide as the keys beside it, and Clear), and
// Search's (SearchKeyboard): a language's letters (ui/keyboard-languages.ts) with Delete, &123 (YouTube's numbers and
// symbols, ABC back) and the language key at the ends of the first three rows, the TV keyboard key (the TV's own
// keyboard: ui/tv-field.ts, as Settings' text page has it) at the fourth's, Space, Clear and Search in its words, or in
// the app's language where one was chosen (wordsOf).

import { setText } from '../core/dom.js';
import { language, tr } from '../core/i18n.js';
import { Keyboard, KeyboardLabels } from './keyboard.js';
import { icon } from './icons.js';
import { composed, erased, GAP, KeyboardLanguage, keyboardLanguage, SYMBOLS } from './keyboard-languages.js';
import { ownKeyboard } from './tv-field.js';

var DELETE = 'Delete';
var NUMBERS = '&123';
var LETTERS = 'ABC';
var LANGUAGE = 'Language';
/** The key that brings the TV's own keyboard (shown as a keyboard) */
var TV = 'TV keyboard';
/** Voice search's key (shown as a microphone), at the end of the last row */
var MIC = 'Voice search';

/** A keyboard with lines of keys (each a string) after a to g */
export function youtubeKeyboard(lines: string[], onChange: (text: string) => void): Keyboard {
    var labels = { space: tr('Space'), del: DELETE, clear: tr('Clear'), spaceUnits: 2 };
    var rows = ['abcdefg'.split('').concat([labels.del])].concat(lines.map(function (line) { return line.split(''); }), [[labels.space, labels.clear]]);
    var keyboard = new Keyboard(labels, onChange, rows);
    sideKey(keyboard, DELETE, 'backspace');
    return keyboard;
}

/** A side key: its icon instead of its label (none: the label stays), styled as a side key */
export function sideKey(keyboard: Keyboard, label: string, name?: string): void {
    var el = keyboard.keyEl(label);
    if (el) {
        el.setAttribute('data-side', '');
        if (name) {
            setText(el, '');
            el.appendChild(icon(name, 'bd-key-icon'));
        }
    }
}

/** A keyboard's Space, Clear and Search (and the field's hint where it is another word): in the app's language where one
 * was chosen for it (the letters picked to type with say nothing of the language read: an app in Romanian, which has
 * no keyboard of its own, said SPACE, CLEAR and SEARCH on the English one), the keyboard's own (YouTube's) where it is
 * that language's, and in an app left in English, as it starts everywhere: there the keyboard is the device's language */
function wordsOf(l: KeyboardLanguage): string[] {
    var app = language();
    return app === 'en' || l.id === app ? l.words : [tr('Space'), tr('Clear'), tr('Search')];
}

export class SearchKeyboard {
    keyboard: Keyboard;
    language: KeyboardLanguage;
    /** Space, Clear, Search and the field's hint where it is another word, as shown (wordsOf) */
    private words: string[];
    /** The numbers and symbols show (&123) */
    private symbols = false;
    /** The language key was pressed; the keys changed (another language, or &123 and ABC: its height may differ) */
    onLanguage: () => void = function () { return undefined; };
    /** The TV keyboard key was pressed */
    onTvKeyboard: () => void = function () { return undefined; };
    /** The microphone key was pressed */
    onVoice: () => void = function () { return undefined; };
    onLayout: () => void = function () { return undefined; };

    /** id: the language (keyboardLanguage); onChange: gets the text after each key */
    constructor(id: string, onChange: (text: string) => void) {
        var self = this;
        this.language = keyboardLanguage(id);
        this.words = wordsOf(this.language);
        this.keyboard = new Keyboard(this.labels(), onChange, this.lines());
        this.keyboard.actions[NUMBERS] = function () { self.showSymbols(true); };
        this.keyboard.actions[LETTERS] = function () { self.showSymbols(false); };
        this.keyboard.actions[LANGUAGE] = function () { self.onLanguage(); };
        this.keyboard.actions[TV] = function () { self.onTvKeyboard(); };
        this.keyboard.actions[MIC] = function () { self.onVoice(); };
        this.keyboard.typer = function (text, key) { return composed(text, key, self.language.compose); };
        this.keyboard.eraser = function (text) { return erased(text, self.language.compose); };
        this.dress();
    }

    /** The submitting key's label (Search) */
    get enter(): string {
        return this.words[2];
    }

    /** The field's hint while nothing is typed */
    get hint(): string {
        return this.words[3] || this.words[2];
    }

    setLanguage(id: string): void {
        this.language = keyboardLanguage(id);
        this.words = wordsOf(this.language);
        this.symbols = false;
        this.draw();
    }

    /** (the focus on the key that swaps back) */
    private showSymbols(on: boolean): void {
        this.symbols = on;
        this.draw(on ? LETTERS : NUMBERS);
    }

    private labels(): KeyboardLabels {
        var words = this.words;
        return { space: words[0], del: DELETE, clear: words[1], enter: words[2], spaceUnits: 2 };
    }

    private draw(focus?: string): void {
        this.keyboard.setLayout(this.labels(), this.lines(), focus);
        this.dress();
        this.onLayout();
    }

    /** The rows (the letters, or the numbers and symbols) with the side keys, then Space, Clear and Search */
    private lines(): string[][] {
        var tv = ownKeyboard() ? TV : '';
        var side = this.symbols ? [DELETE, LETTERS, '', tv] : [DELETE, NUMBERS, LANGUAGE, tv];
        var lines = (this.symbols ? SYMBOLS : this.language.rows).map(function (row, i) {
            var keys = row.split('').map(function (c) { return c === GAP ? '' : c; });
            return side[i] ? keys.concat([side[i]]) : keys;
        });
        // (Space 2 wide, Clear, Search 2 wide, then gaps to put the microphone under the side keys)
        var last = this.words.slice(0, 3);
        var width = Math.max.apply(null, lines.map(function (l) { return l.length; }));
        for (var units = 5; units < width - 1; units++) {
            last.push('');
        }
        lines.push(last.concat([MIC]));
        return lines;
    }

    /** The side keys' looks */
    private dress(): void {
        sideKey(this.keyboard, DELETE, 'backspace');
        sideKey(this.keyboard, NUMBERS);
        sideKey(this.keyboard, LETTERS);
        sideKey(this.keyboard, LANGUAGE, 'language');
        sideKey(this.keyboard, TV, 'keyboard');
        sideKey(this.keyboard, MIC, 'mic');
    }
}
