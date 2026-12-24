// An on-screen keyboard for the remote's arrows and OK: a default layout
// (a-å, digits, a wide space key) or lines of keys the app supplies (e.g. an
// address keyboard). The app labels the special keys (space, delete, clear,
// and optionally enter: onEnter). Left/Right wrap within a line; Up/Down go
// to the key under the same spot. Up on the first line and Down on the last
// are not handled, so the surrounding screen can move focus. Only the keys
// losing and gaining focus are restyled. A layout can be swapped (setLayout),
// an empty label is a gap no focus lands on, keys can run actions (actions)
// and what a key types can be worked out from the text (typer). A click (the
// Magic Remote's pointer) moves the focus to the key under it and types it.
// A plugged-in keyboard types by itself (typeKey: its letters, Backspace; issue
// #32), and its Enter then hands the text over as the enter key does.

import { h, setClass } from '../core/dom.js';
import { digit, KEY, typedChar } from '../core/keys.js';
import { takesPointer } from '../core/pointer.js';

export interface KeyboardLabels {
    space: string;
    del: string;
    clear: string;
    /** Label of a key that calls onEnter (absent: no such key) */
    enter?: string;
    /** Key widths Space spans (default 3) */
    spaceUnits?: number;
}

/** A plugged-in keyboard's Backspace */
var BACKSPACE = 8;

interface Key {
    label: string;
    el: HTMLElement;
    /** Unit position, for Up/Down between lines */
    start: number;
    units: number;
}

export class Keyboard {
    el: HTMLElement;
    text = '';
    private keys: Key[][] = [];
    private line = 0;
    private col = 0;
    private focused = false;
    private marked: Key | null = null;
    /** The text was last changed by a plugged-in keyboard (typeKey), no arrow, OK or click on the keys since and the
     * focus not gone from them (setFocused): its Enter (OK's code) is then the enter key, not the key the focus happens
     * to stand on. A key that is none of the remote's (Shift held on after a sign, its repeats) leaves it */
    byKeys = false;
    /** Called when the enter key is pressed */
    onEnter: () => void = function () { return undefined; };
    /** Keys that run something instead of typing, by label */
    actions: { [label: string]: () => void } = {};
    /** The text after a key types (default: the key added at the end), and after Delete (default: its last character
     * gone) */
    typer: (text: string, key: string) => string = function (text, key) { return text + key; };
    eraser: (text: string) => string = function (text) { return text.slice(0, -1); };

    /** onChange: gets the text after each key; lines: custom keys, line by line (special keys by their labels),
     * instead of the default layout */
    constructor(private labels: KeyboardLabels, private onChange: (text: string) => void, lines?: string[][]) {
        this.el = h('div', 'bd-keyboard');
        this.setLayout(labels, lines || [
            'abcdefghijklmno'.split(''),
            'pqrstuvwxyzæøå'.split('').concat([labels.del]),
            '1234567890'.split('').concat([labels.space, labels.clear])
        ]);
    }

    /** Other keys (and labels for the special ones): the focus on the key labelled focus, else on the same key, else
     * as near its place as the new lines allow */
    setLayout(labels: KeyboardLabels, lines: string[][], focus?: string): void {
        var was = this.keys.length ? this.focusedLabel : '';
        this.labels = labels;
        var wide: { [label: string]: number } = {};
        wide[labels.space] = labels.spaceUnits || 3;
        wide[labels.clear] = 2;
        if (labels.enter) {
            wide[labels.enter] = 2;
        }
        this.el.innerHTML = '';
        this.keys = [];
        this.marked = null;
        for (var l = 0; l < lines.length; l++) {
            var lineEl = h('div', 'bd-keyboard-line');
            var keys: Key[] = [];
            var start = 0;
            for (var k = 0; k < lines[l].length; k++) {
                var label = lines[l][k];
                var units = wide[label] || 1;
                var el = h('div', label ? keyClass(units, false) : 'bd-key bd-key--gap', label);
                lineEl.appendChild(el);
                if (label) {
                    keys.push({ label: label, el: el, start: start, units: units });
                    this.pointTo(el, l, keys.length - 1);
                }
                start += units;
            }
            this.el.appendChild(lineEl);
            this.keys.push(keys);
        }
        this.line = Math.min(this.line, this.keys.length - 1);
        this.col = Math.max(0, Math.min(this.col, this.keys[this.line].length - 1));
        var at = this.find(focus || was);
        if (at) {
            this.line = at[0];
            this.col = at[1];
        }
        this.mark();
    }

    /** The line and place of the key with this label (null: none) */
    private find(label: string): number[] | null {
        for (var l = 0; label && l < this.keys.length; l++) {
            for (var k = 0; k < this.keys[l].length; k++) {
                if (this.keys[l][k].label === label) {
                    return [l, k];
                }
            }
        }
        return null;
    }

    get onFirstLine(): boolean {
        return this.line === 0;
    }

    /** The focused key's label */
    get focusedLabel(): string {
        return this.keys[this.line][this.col].label;
    }

    /** The key element with this label, or null */
    keyEl(label: string): HTMLElement | null {
        var at = this.find(label);
        return at ? this.keys[at[0]][at[1]].el : null;
    }

    /** Focus is on the leftmost key (Left would wrap to the right) */
    get atLeftEdge(): boolean {
        return this.col === 0;
    }

    setFocused(focused: boolean): void {
        // (the focus gone elsewhere, by the remote or the pointer: back on the keys, OK is the focused key's)
        if (!focused) {
            this.byKeys = false;
        }
        this.focused = focused;
        this.mark();
    }

    onKey(code: number): boolean {
        var keys = this.keys[this.line];
        var byKeys = this.byKeys;
        switch (code) {
            case KEY.LEFT:
                this.col = (this.col + keys.length - 1) % keys.length;
                break;
            case KEY.RIGHT:
                this.col = (this.col + 1) % keys.length;
                break;
            case KEY.UP:
                if (this.line === 0) {
                    this.byKeys = false;
                    return false;
                }
                this.toLine(this.line - 1);
                break;
            case KEY.DOWN:
                if (this.line === this.keys.length - 1) {
                    this.byKeys = false;
                    return false;
                }
                this.toLine(this.line + 1);
                break;
            case KEY.OK:
                // (a plugged-in keyboard's Enter after its typing: the enter key, where there is one; never the key
                // the focus stands on, which it did not choose)
                if (!byKeys) {
                    this.press(keys[this.col].label);
                } else if (this.labels.enter) {
                    this.press(this.labels.enter);
                }
                break;
            default:
                return false;
        }
        // (an arrow or OK, also an arrow at the keys' edge that moved nothing here)
        this.byKeys = false;
        this.mark();
        return true;
    }

    /** Types the digit of a remote number key; returns whether it was one */
    typeDigit(code: number): boolean {
        var n = digit(code);
        if (n >= 0) {
            this.type(String(n));
        }
        return n >= 0;
    }

    /** Types what a key types by itself: a plugged-in keyboard's character (core/keys.ts typedChar: through typer, as
     * the key of that label) or its Backspace (eraser), else a remote's number key; returns whether it was one. A
     * digit says nothing of a keyboard (the remote has number keys too): typed as a number key's, byKeys left as it is */
    typeKey(code: number): boolean {
        var char = typedChar();
        if (code === BACKSPACE) {
            this.byKeys = true;
            this.setText(this.eraser(this.text));
            return true;
        }
        if (char >= '0' && char <= '9') {
            this.type(char);
            return true;
        }
        if (char) {
            this.byKeys = true;
            this.setText(this.typer(this.text, char));
            return true;
        }
        return this.typeDigit(code);
    }

    type(chars: string): void {
        this.setText(this.text + chars);
    }

    /** Sets the starting text (e.g. a saved address) without calling onChange; nothing of it typed here (byKeys: a
     * page opened again starts with OK the focused key's) */
    setValue(text: string): void {
        this.text = text;
        this.byKeys = false;
    }

    private press(label: string): void {
        if (this.actions[label]) {
            this.actions[label]();
        } else if (label === this.labels.enter) {
            this.onEnter();
        } else if (label === this.labels.del) {
            this.setText(this.eraser(this.text));
        } else if (label === this.labels.clear) {
            this.setText('');
        } else {
            this.setText(this.typer(this.text, label === this.labels.space ? ' ' : label));
        }
    }

    private setText(text: string): void {
        this.text = text;
        this.onChange(text);
    }

    /** Moves to the key under the same spot on another line */
    private toLine(line: number): void {
        var key = this.keys[this.line][this.col];
        var middle = key.start + key.units / 2;
        var keys = this.keys[line];
        this.col = keys.length - 1;
        for (var i = 0; i < keys.length; i++) {
            if (middle < keys[i].start + keys[i].units) {
                this.col = i;
                break;
            }
        }
        this.line = line;
    }

    /** A click on el focuses the key at line, col (then OK types it) */
    private pointTo(el: HTMLElement, line: number, col: number): void {
        var self = this;
        takesPointer(el, function () {
            self.byKeys = false;
            self.line = line;
            self.col = col;
            self.mark();
            return {};
        });
    }

    private mark(): void {
        var want = this.focused ? this.keys[this.line][this.col] : null;
        if (want !== this.marked) {
            if (this.marked) {
                setClass(this.marked.el, keyClass(this.marked.units, false));
            }
            if (want) {
                setClass(want.el, keyClass(want.units, true));
            }
            this.marked = want;
        }
    }
}

function keyClass(units: number, focused: boolean): string {
    return (units > 1 ? 'bd-key bd-key--wide' + units : 'bd-key') + (focused ? ' bd-key--focused' : '');
}
