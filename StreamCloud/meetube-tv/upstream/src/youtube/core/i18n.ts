// The app's own texts in the language chosen in Settings (English: as they are written): tr('…'). A text is looked
// up by its English ({1}, {2}, {3} in it filled in after); one the language's table lacks stays English. The table
// (lang/<code>.json beside index.html: English text -> translation) is read once, synchronously, when this module
// first runs: before any screen is made, so texts made when a module starts are translated too. YouTube's own texts
// (titles, its shelves) are not these.

import { load, save } from './store.js';

/** The languages the app's texts come in, each by its own name: English first, then as YouTube's own language menu has
 * them (its order, its names). Their codes are YouTube's (hl): the app asks YouTube in the language chosen */
export var LANGUAGES: { code: string; name: string }[] = [
    { code: 'en', name: 'English' },
    { code: 'af', name: 'Afrikaans' },
    { code: 'az', name: 'Azərbaycan' },
    { code: 'id', name: 'Bahasa Indonesia' },
    { code: 'ms', name: 'Bahasa Malaysia' },
    { code: 'bs', name: 'Bosanski' },
    { code: 'ca', name: 'Català' },
    { code: 'cs', name: 'Čeština' },
    { code: 'da', name: 'Dansk' },
    { code: 'de', name: 'Deutsch' },
    { code: 'et', name: 'Eesti' },
    { code: 'es', name: 'Español' },
    { code: 'eu', name: 'Euskara' },
    { code: 'fil', name: 'Filipino' },
    { code: 'fr', name: 'Français' },
    { code: 'gl', name: 'Galego' },
    { code: 'hr', name: 'Hrvatski' },
    { code: 'zu', name: 'IsiZulu' },
    { code: 'is', name: 'Íslenska' },
    { code: 'it', name: 'Italiano' },
    { code: 'sw', name: 'Kiswahili' },
    { code: 'lv', name: 'Latviešu valoda' },
    { code: 'lt', name: 'Lietuvių' },
    { code: 'hu', name: 'Magyar' },
    { code: 'nl', name: 'Nederlands' },
    { code: 'no', name: 'Norsk' },
    { code: 'uz', name: 'O‘zbek' },
    { code: 'pl', name: 'Polski' },
    { code: 'pt-PT', name: 'Português' },
    { code: 'pt', name: 'Português (Brasil)' },
    { code: 'ro', name: 'Română' },
    { code: 'sq', name: 'Shqip' },
    { code: 'sk', name: 'Slovenčina' },
    { code: 'sl', name: 'Slovenščina' },
    { code: 'sr-Latn', name: 'Srpski' },
    { code: 'fi', name: 'Suomi' },
    { code: 'sv', name: 'Svenska' },
    { code: 'vi', name: 'Tiếng Việt' },
    { code: 'tr', name: 'Türkçe' },
    { code: 'be', name: 'Беларуская' },
    { code: 'bg', name: 'Български' },
    { code: 'ky', name: 'Кыргызча' },
    { code: 'kk', name: 'Қазақ Тілі' },
    { code: 'mk', name: 'Македонски' },
    { code: 'mn', name: 'Монгол' },
    { code: 'ru', name: 'Русский' },
    { code: 'sr', name: 'Српски' },
    { code: 'uk', name: 'Українська' },
    { code: 'el', name: 'Ελληνικά' },
    { code: 'iw', name: 'עברית' },
    { code: 'ur', name: 'اردو' },
    { code: 'ar', name: 'العربية' },
    { code: 'fa', name: 'فارسی' },
    { code: 'hi', name: 'हिन्दी' },
    { code: 'bn', name: 'বাংলা' },
    { code: 'th', name: 'ภาษาไทย' },
    { code: 'zh-CN', name: '中文 (简体)' },
    { code: 'zh-TW', name: '中文 (繁體)' },
    { code: 'zh-HK', name: '中文 (香港)' },
    { code: 'ja', name: '日本語' },
    { code: 'ko', name: '한국어' }
];

var LANGUAGE_KEY = 'youtube.language';

// (zh-Hans: the Simplified Chinese of 2.0, now zh-CN)
var code = known((load<string>(LANGUAGE_KEY) || 'en').replace(/^zh-Hans$/, 'zh-CN'));
var table: { [english: string]: string } = code === 'en' ? {} : readJson('lang/' + code + '.json') || {};
/** A language read right to left: each paragraph takes the direction of its own text (app.css by-rtl), so it sits at
 * the right and English titles at the left, while the screens keep their layout and the arrows move as they look; its
 * texts start with a right-to-left mark, so one that begins with a Latin word (OK, YouTube) still reads from the right */
var RTL = rightToLeft();
var MARK = RTL ? '\u200f' : '';
if (RTL) {
    document.documentElement.className += ' by-rtl';
    document.documentElement.lang = code;
}

/** A text of a language written right to left that would be laid out from the left: it has that language's letters,
 * but begins with a Latin word or with a value filled in ("MeeTube TV {1} متوفر.", "OK השהיה", "{1} إعجاب") */
var FROM_THE_LEFT = /^[^A-Za-z\u00c0-\u024f\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc{]*[A-Za-z\u00c0-\u024f{][\s\S]*[\u0590-\u08ff\ufb1d-\ufdff\ufe70-\ufefc]/;

// A language written right to left: a text takes its direction from its first letter (rightToLeftRules), so those of
// its table that begin otherwise get the mark that says "from the right" before them (U+200F, which has no width), each
// form of a count's text by itself. Once, as the table is read (some forty to a hundred and eighty of its texts; only
// a count's text has forms, so the others are not taken apart); the tables carry no marks.
if (rightToLeft()) {
    markFromTheRight();
}

function markFromTheRight(): void {
    for (var english in table) {
        var text = table[english];
        table[english] = text.indexOf('|') < 0 ? fromTheRight(text) : text.split('|').map(fromTheRight).join('|');
    }
}

function fromTheRight(text: string): string {
    return FROM_THE_LEFT.test(text) ? '\u200f' + text : text;
}

/** code if the app has it, else English */
function known(c: string): string {
    return LANGUAGES.some(function (l) { return l.code === c; }) ? c : 'en';
}

/** A JSON object beside index.html, read at once (synchronously; null if it cannot be read) */
export function readJson(path: string): any {
    try {
        var xhr = new XMLHttpRequest();
        xhr.open('GET', path, false);
        xhr.send();
        var parsed = JSON.parse(xhr.responseText);
        return parsed && typeof parsed === 'object' ? parsed : null;
    } catch (e) {
        return null;
    }
}

/** text in the chosen language, {1}, {2}, {3} replaced by a, b, c */
export function tr(text: string, a?: string | number, b?: string | number, c?: string | number): string {
    var out = table[text] ? MARK + table[text] : text;
    if (a !== undefined) {
        var values = [a, b, c];
        out = out.replace(/\{([123])\}/g, function (all, n) {
            var v = values[+n - 1];
            return v === undefined ? all : String(v);
        });
    }
    return out;
}

/** text for a count n (a whole number) in the chosen language, {1} replaced by n: its table's forms, separated by |,
 * in the order of Unicode CLDR's plural categories the language has (pluralForm), the one n takes; English and a
 * language with one form, as written. shown: the count as it is written, where that is not n ("20K") */
export function trn(text: string, n: number, shown?: string): string {
    var forms = (table[text] || text).split('|');
    return (table[text] ? MARK : '') + forms[forms.length > 1 ? Math.min(forms.length - 1, pluralForm(code, n, forms.length)) : 0].replace(/\{1\}/g, shown || String(n));
}

/** Which of count forms a whole number n takes in language c, by Unicode CLDR's plural rules (cardinal), its forms in
 * the order of its categories: one, two, few, many, other where it has them; Latvian zero, one, other; Arabic all six
 * (zero, one, two, few for …03 to …10, many for …11 to …99, other); Hebrew one, two, other; Persian, Hindi and Bengali
 * count 0 with one, as French; Thai has one form. A third form in Spanish, Catalan, Galician, French, Italian and
 * Portuguese: the millions' ("1,2 M de vues") */
export function pluralForm(c: string, n: number, count: number): number {
    var ten = n % 10;
    var hundred = n % 100;
    var teen = hundred >= 11 && hundred <= 19;
    var fewEnd = ten >= 2 && ten <= 4 && !(hundred >= 12 && hundred <= 14);
    if (count >= 6 && c === 'ar') {
        return n === 0 ? 0 : n === 1 ? 1 : n === 2 ? 2 : hundred >= 3 && hundred <= 10 ? 3 : hundred >= 11 ? 4 : 5;
    }
    if (count >= 4 && c === 'sl') {
        return hundred === 1 ? 0 : hundred === 2 ? 1 : hundred === 3 || hundred === 4 ? 2 : 3;
    }
    if (count >= 3) {
        switch (c) {
            case 'es': case 'ca': case 'gl': case 'fr': case 'it': case 'pt': case 'pt-PT':
                if (n >= 1e6) {
                    return 2;
                }
                break;
            case 'iw':
                return n === 1 ? 0 : n === 2 ? 1 : 2;
            case 'ru': case 'uk': case 'be': case 'sr': case 'sr-Latn': case 'hr': case 'bs':
                return ten === 1 && hundred !== 11 ? 0 : fewEnd ? 1 : 2;
            case 'pl':
                return n === 1 ? 0 : fewEnd ? 1 : 2;
            case 'cs': case 'sk':
                return n === 1 ? 0 : n >= 2 && n <= 4 ? 1 : 2;
            case 'lt':
                return ten === 1 && !teen ? 0 : ten >= 2 && !teen ? 1 : 2;
            case 'lv':
                return ten === 0 || teen ? 0 : ten === 1 && hundred !== 11 ? 1 : 2;
            case 'ro':
                return n === 1 ? 0 : n === 0 || hundred >= 1 && hundred <= 19 ? 1 : 2;
        }
    }
    switch (c) {
        case 'is': case 'mk':
            return ten === 1 && hundred !== 11 ? 0 : 1;
        case 'fr': case 'pt': case 'fa': case 'hi': case 'bn':
            return n < 2 ? 0 : 1;
    }
    return n === 1 ? 0 : 1;
}

/** The chosen language's code ('en' by default) */
export function language(): string {
    return code;
}

/** Whether the chosen language is written right to left (Hebrew, Urdu, Arabic, Persian) */
export function rightToLeft(): boolean {
    return code === 'ar' || code === 'fa' || code === 'iw' || code === 'ur';
}

/** The page's rules for a language written right to left ('' for every other: its page gets no rule of them to
 * match). Each text takes its direction from its own letters: a sentence's full stop, a number and a Latin name in it
 * stand where its readers expect them, and a title in Latin letters stays as it is. The screens stay as they are laid
 * out (the sidebar on the left, rows running to the right, every text beginning at its box's left edge, the TV's own
 * keyboard's field too): seen on the 2017 TV, a text that went to its box's right edge by its letters stood apart from
 * the Latin names beside it (a row's heading at the screen's far side, a tile's counts right under its title left).
 * main.ts puts them on the page at the start as a style of its own, there before the first screen is made (a sheet
 * linked then could come after it and have that screen laid out twice). The time a video ends stands among its words as
 * a part of its own (player/video-clock.ts), so that line has no letters to take its direction from: told here. */
export function rightToLeftRules(): string {
    return rightToLeft() ? '* { unicode-bidi: -webkit-plaintext; unicode-bidi: plaintext; } html, input { text-align: left; }' +
        ' .by-video-ends { direction: rtl; unicode-bidi: normal; } .by-video-end { direction: ltr; }' : '';
}

/** Chooses the app's language; it applies from the next start (the caller restarts the app) */
export function setLanguage(c: string): void {
    save(LANGUAGE_KEY, c);
}
