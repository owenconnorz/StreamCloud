// Builds the app into apps/youtube-client: the TypeScript to ES5 (build/tsc), each entry as one script (rollup) with
// the version from appinfo.json, then compact: no comments, indentation or needless spaces, its variables' names
// shortened (every function's name and every line as written), in plain ASCII (the TV holds such a script at one
// byte per character, else at two). Usage: npm run build
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { modulesOf, numbered, split, startList } from './tools/split.mjs';
import * as acorn from 'acorn';
import ts from 'typescript';

const folder = 'apps/youtube-client';
const version = JSON.parse(fs.readFileSync(folder + '/appinfo.json', 'utf8')).version;
const bundles = {"main":"app.js","parse-worker":"parse.js"};
// (node on the tools' own scripts: node_modules/.bin has no runnable file on Windows)
const run = (script, args) => execFileSync(process.execPath, [script, ...args], { stdio: 'inherit' });
run('node_modules/typescript/bin/tsc', ['-p', '.']);
for (const [entry, file] of Object.entries(bundles)) {
    const out = folder + '/' + file;
    run('node_modules/rollup/dist/bin/rollup', ['build/tsc/src/youtube/' + entry + '.js', '--format', 'iife', '--file', out, '--silent']);
    fs.writeFileSync(out, compact(fs.readFileSync(out, 'utf8').split('__STREAMCLOUD_VERSION__').join(version)));
}
// The app's script again as three beside app.js (tools/split.mjs; index.html takes them on a webOS TV with a
// Chrome engine): the first with what src/youtube/start-list.txt says a start of the app runs,
// the third part with what src/youtube/more-list.txt says a start on another start page runs besides,
// and the rest, which the app reads once its first screen is shown. The same program, each compact as app.js is
const cut = {"list":"src/youtube/start-list.txt","start":"app-start.js","rest":"app-rest.js","whole":0.3333333333333333,"moreList":"src/youtube/more-list.txt","more":"app-more.js"};
const versioned = (text) => text.split('__STREAMCLOUD_VERSION__').join(version);
const entry = path.resolve('build/tsc/src/youtube/main.js');
run('node_modules/rollup/dist/bin/rollup', [entry, '--format', 'iife', '--file', 'build/whole.js', '--silent']);
const whole = versioned(fs.readFileSync('build/whole.js', 'utf8'));
const third = cut.more ? { list: startList(cut.moreList), file: cut.more } : undefined;
const made = split(whole, await modulesOf(entry, whole, path.resolve('build/tsc/src'), versioned), startList(cut.list), cut.rest, cut.piece, cut.whole, undefined, third);
fs.writeFileSync(folder + '/' + cut.start, compact(made.start));
if (third) {
    fs.writeFileSync(folder + '/' + cut.more, numbered(compact(made.more)));
}
fs.writeFileSync(folder + '/' + cut.rest, numbered(compact(made.rest)));
// The Android app's own scripts (README.md: copied into its assets with the app): built outside the app's folder,
// which webOS's package takes whole. Each runs beside app.js, which has the app's modules, or is the only script of a
// page of its own (android/app/src/main/web): a module a script uses nothing of stays out of it whole
const android = {"android/native":"native.js","home-job":"home-job.js"};
fs.mkdirSync('build/android', { recursive: true });
for (const [entry, file] of Object.entries(android)) {
    const out = 'build/android/' + file;
    run('node_modules/rollup/dist/bin/rollup', ['build/tsc/src/youtube/' + entry + '.js', '--format', 'iife', '--file', out, '--silent', '--no-treeshake.moduleSideEffects']);
    fs.writeFileSync(out, compact(fs.readFileSync(out, 'utf8')));
}

// The Android project's assets: the web app, with the page laid out 1280 wide and the Android scripts beside it
const assets = 'android/app/src/main/assets';
fs.rmSync(assets, { recursive: true, force: true });
fs.cpSync(folder, assets, { recursive: true });
fs.copyFileSync('build/android/native.js', assets + '/native.js');
fs.copyFileSync('android/app/src/main/web/native.css', assets + '/native.css');
fs.copyFileSync('build/android/home-job.js', assets + '/home-job.js');
fs.copyFileSync('android/app/src/main/web/home-job.html', assets + '/home-job.html');
// (the two-part script is for webOS only: Android reads app.js)
fs.rmSync(assets + '/' + cut.start);
fs.rmSync(assets + '/' + cut.more, { force: true });
fs.rmSync(assets + '/' + cut.rest);
const page = fs.readFileSync(assets + '/index.html', 'utf8')
    .replace('<meta charset="utf-8">', '$&\n<meta name="viewport" content="width=1280, user-scalable=no">')
    .replace('</head>', '<link rel="stylesheet" href="native.css">\n$&')
    .replace(/<script>document\.write\([^\n]*'app\.js'[^\n]*<\/script>/, '$&\n<script src="native.js"></script>');
if (!page.includes('width=1280') || !page.includes('native.css') || !page.includes('native.js')) {
    throw new Error('index.html: a line the Android app needs was not added');
}
fs.writeFileSync(assets + '/index.html', page);

function compact(code, readable, spoil) {
    const comments = [];
    acorn.parse(code, { ecmaVersion: 5, onComment: (block, text, start, end) => comments.push([start, end]) });
    let out = '';
    let at = 0;
    for (const [start, end] of comments) {
        out += code.slice(at, start) + (/[\n\r]/.test(code.slice(start, end)) ? '\n' : ' ');
        at = end;
    }
    out += code.slice(at);
    const plain = out.replace(/^[ \t]+/gm, '').replace(/[ \t]+$/gm, '').replace(/\n{2,}/g, '\n');
    // Each token as it is written, with a mark where a line break comes before it
    const read = (text) => {
        const tokens = [...acorn.tokenizer(text, { ecmaVersion: 5 })];
        return tokens.map((t, i) => ({ text: text.slice(t.start, t.end), label: t.type.label, start: t.start, end: t.end, broken: i > 0 && text.slice(tokens[i - 1].end, t.start).indexOf('\n') >= 0 }));
    };
    // Two tokens that would read as another one side by side: two words or numbers, + + and - -, a number's dot, a
    // slash on either side (a division beside a regular expression), and < ! (with -- after it: an HTML comment)
    const wordy = (c) => /[A-Za-z0-9_$\\]/.test(c) || c > '\x7f';
    const apart = (a, b) => wordy(a) && (wordy(b) || b === '.') || (a === '+' || a === '-') && a === b || a === '/' || b === '/' || a === '<' && b === '!';
    const tokens = read(plain);
    const across = tokens.find((t) => /[\n\r\u2028\u2029]/.test(t.text));
    if (across) {
        throw new Error('compact: a string continued on the next line (that line\'s leading spaces are the string\'s, and would be lost): ' + JSON.stringify(across.text.slice(0, 80)));
    }
    const parts = [tokens.length ? plain.slice(0, tokens[0].start) : plain];
    tokens.forEach((t, i) => {
        if (i) {
            const before = tokens[i - 1];
            parts.push(t.broken ? '\n' : before.end < t.start && apart(before.text[before.text.length - 1], t.text[0]) ? ' ' : '');
        }
        parts.push(t.text);
    });
    if (tokens.length) {
        parts.push(plain.slice(tokens[tokens.length - 1].end));
    }
    const tight = parts.join('');
    const again = read(tight);
    const other = tokens.length === again.length ? tokens.findIndex((t, i) => t.text !== again[i].text || t.broken !== again[i].broken) : Math.min(tokens.length, again.length);
    if (other >= 0) {
        throw new Error('compact: the script without its spaces is another program at ' + JSON.stringify(tokens.slice(Math.max(0, other - 3), other + 3).map((t) => t.text).join(' ')));
    }
    // (a character beyond ASCII that has a backslash of its own before it is that character, in a string and in a
    // regular expression: its backslash goes, or the escape would be read as a backslash and the letters after it)
    const ascii = (text) => text.replace(/(\\*)([\u0080-\uffff])/g, (all, slashes, c) => slashes.slice(slashes.length % 2) + '\\u' + c.charCodeAt(0).toString(16).padStart(4, '0'));
    if (readable) {
        if (typeof readable !== 'function') {
            return ascii(tight);
        }
        readable(ascii(tight));
    }

    // The scopes of a script as ES5 has them (the script, a function, a function expression's own name, a catch
    // clause) and, for every identifier that names a variable, which one: [node, binding or null] in the order
    // they are written
    const analyse = (text) => {
        const scopes = [];
        const seen = [];
        const taken = [];
        const scope = (parent, kind) => {
            const s = { parent: parent, kind: kind, names: new Map(), free: new Set(), globals: new Set(), kept: new Set() };
            scopes.push(s);
            return s;
        };
        const each = (node, fn) => {
            for (const key in node) {
                const v = node[key];
                if (Array.isArray(v)) {
                    v.forEach((c) => { if (c && typeof c.type === 'string') { fn(c); } });
                } else if (v && typeof v.type === 'string') {
                    fn(v);
                }
            }
        };
        // (a var or a function declared anywhere in a function is the whole function's)
        const own = (s) => { while (s.kind !== 'function' && s.kind !== 'script') { s = s.parent; } return s; };
        const declare = (s, name) => {
            let b = s.names.get(name);
            if (!b) {
                // (what the script declares outside every function is the page's or the worker's own: kept)
                b = { name: name, scope: s, keep: s.kind === 'script', ids: [], fns: [] };
                s.names.set(name, b);
            }
            return b;
        };
        const lookup = (s, name) => {
            for (; s; s = s.parent) {
                const b = s.names.get(name);
                if (b) { return b; }
            }
            return null;
        };
        // An identifier at node, read from scope s, as the variable b (looked up when not given): every scope
        // between the two has b used under it, or, of a name the script does not declare, that name
        const use = (node, s, b) => {
            b = b || lookup(s, node.name);
            if (b) {
                b.ids.push(node);
                for (let t = s; t !== b.scope; t = t.parent) { t.free.add(b); }
            } else {
                for (let t = s; t; t = t.parent) { t.globals.add(node.name); }
            }
            seen.push([node, b]);
        };
        const hoist = (node, s) => {
            if (node.type === 'FunctionExpression') { return; }
            if (node.type === 'FunctionDeclaration') {
                const b = declare(s, node.id.name);
                b.keep = true;
                b.fns.push(node);
                return;
            }
            if (node.type === 'VariableDeclaration') { node.declarations.forEach((d) => declare(s, d.id.name)); }
            each(node, (c) => hoist(c, s));
        };
        // Whether the engine names a function by what node is assigned to: a function, or an object or a choice
        // holding one; not what a call returns
        const holds = (node) => {
            if (!node || node.type === 'CallExpression' || node.type === 'NewExpression') { return false; }
            if (node.type === 'FunctionExpression') { return true; }
            let found = false;
            each(node, (c) => { found = found || holds(c); });
            return found;
        };
        const keepIn = (node, s) => {
            if (node.type === 'Identifier') {
                const b = lookup(s, node.name);
                if (b) { b.keep = true; }
            } else if (node.type === 'MemberExpression') {
                keepIn(node.object, s);
                if (node.computed) { keepIn(node.property, s); }
            }
        };
        const body = (node, s) => {
            const f = scope(s, 'function');
            f.node = node;
            node.params.forEach((p) => use(p, f, declare(f, p.name)));
            hoist(node.body, f);
            visit(node.body, f);
        };
        const visit = (node, s) => {
            switch (node.type) {
            case 'Identifier':
                if (node.name !== 'arguments') { use(node, s); }
                return;
            case 'FunctionDeclaration':
                use(node.id, s, own(s).names.get(node.id.name));
                body(node, s);
                return;
            case 'FunctionExpression': {
                let inner = s;
                if (node.id) {
                    inner = scope(s, 'name');
                    const named = declare(inner, node.id.name);
                    named.keep = true;
                    use(node.id, inner, named);
                }
                body(node, inner);
                return;
            }
            case 'CatchClause': {
                const c = scope(s, 'catch');
                use(node.param, c, declare(c, node.param.name));
                visit(node.body, c);
                return;
            }
            case 'VariableDeclarator': {
                const b = own(s).names.get(node.id.name);
                // (a var in a catch clause named as its parameter declares one variable and sets the other)
                const set = lookup(s, node.id.name);
                if (set !== b) { b.keep = set.keep = true; }
                use(node.id, s, b);
                if (node.init) {
                    if (holds(node.init)) { b.keep = true; }
                    if (node.init.type === 'FunctionExpression') { set.fns.push(node.init); }
                    visit(node.init, s);
                }
                return;
            }
            case 'AssignmentExpression':
                if (holds(node.right)) { keepIn(node.left, s); }
                if (node.right.type === 'FunctionExpression' && node.left.type === 'Identifier') {
                    const given = lookup(s, node.left.name);
                    if (given) { given.fns.push(node.right); }
                }
                if (node.operator === '+=' && node.right.type === 'Identifier') { taken.push([node.right.name, s]); }
                break;
            case 'MemberExpression':
                visit(node.object, s);
                if (node.computed) { visit(node.property, s); }
                return;
            case 'Property':
                visit(node.value, s);
                return;
            case 'LabeledStatement':
                visit(node.body, s);
                return;
            case 'BreakStatement':
            case 'ContinueStatement':
                return;
            case 'WithStatement':
                throw new Error('compact: a with statement: the names inside it are not known until it runs');
            case 'CallExpression':
                if (node.callee.type === 'Identifier' && node.callee.name === 'eval') {
                    throw new Error('compact: a direct eval: its code would read this script\'s variables by their names');
                }
                if (node.callee.type === 'MemberExpression' && !node.callee.computed && node.callee.property.name === 'toString' && node.callee.object.type === 'Identifier' && !node.arguments.length) {
                    taken.push([node.callee.object.name, s]);
                }
                if (node.callee.type === 'Identifier' && node.callee.name === 'String' && node.arguments.length === 1 && node.arguments[0].type === 'Identifier') {
                    taken.push([node.arguments[0].name, s]);
                }
                break;
            // (a function added to anything gives its text; a name that holds no function is passed over below)
            case 'BinaryExpression':
                if (node.operator === '+') {
                    [node.left, node.right].forEach((side) => { if (side.type === 'Identifier') { taken.push([side.name, s]); } });
                }
                break;
            }
            each(node, (c) => visit(c, s));
        };
        const ast = acorn.parse(text, { ecmaVersion: 5 });
        const top = scope(null, 'script');
        hoist(ast, top);
        visit(ast, top);
        // A function whose text is taken runs elsewhere (a worker, another page), with none of this script's
        // variables: of every function the name was given (its own name, a declaration's or an expression's, is in
        // its text)
        for (const [name, s] of taken) {
            const b = lookup(s, name);
            for (const f of b && b.fns.length ? scopes.filter((x) => x.kind === 'function' && b.fns.indexOf(x.node) >= 0) : []) {
                const outside = [...f.free].filter((x) => x !== b && !(x.scope === f.parent && f.parent.kind === 'name'));
                if (outside.length) {
                    throw new Error('compact: the text of ' + name + ' is taken (' + name + '.toString(), String(' + name + ') or ' + name + ' added to a string), and it uses ' + outside.map((x) => x.name).join(', ') + ' from outside itself');
                }
            }
        }
        // (the kept names declared in a scope or under it: scopes are listed parents first)
        for (let i = scopes.length - 1; i >= 0; i--) {
            const s = scopes[i];
            s.names.forEach((b) => { if (b.keep) { s.kept.add(b.name); } });
            if (s.parent) { s.kept.forEach((n) => s.parent.kept.add(n)); }
        }
        seen.sort((a, b) => a[0].start - b[0].start);
        return { scopes: scopes, seen: seen };
    };

    // The names: each scope's variables by how often they are written, the shortest name first that is no word of
    // the language (nor one a newer engine or TypeScript reads as one in some place), no name the script leaves as
    // it is under that scope, none in use there from outside it, and not that of a function around it
    const WORDS = new Set(('break case catch continue debugger default delete do else finally for function if in instanceof new return switch this throw try typeof '
        + 'var void while with class const enum export extends import super implements interface let package private protected public static yield '
        + 'null true false undefined NaN Infinity eval arguments as is of get set any async await type').split(' '));
    const FIRST = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ$_', REST = FIRST + '0123456789';
    const nameAt = (n) => {
        let name = FIRST[n % FIRST.length];
        for (n = Math.floor(n / FIRST.length); n > 0; n = Math.floor((n - 1) / REST.length)) {
            name += REST[(n - 1) % REST.length];
        }
        return name;
    };
    const before = analyse(tight);
    const edits = [];
    for (const s of before.scopes) {
        const used = new Set(s.globals);
        s.kept.forEach((n) => used.add(n));
        s.free.forEach((b) => used.add(b.to || b.name));
        // (nor the name of a function it is in, a precaution: Safari 10's engine refused a parameter named as its
        // own function in strict code, "Cannot declare a parameter named ... as it shadows the name of a strict mode
        // function"; what the engines of webOS 1.x and 2.x make of one is not known, and the app runs there too)
        for (let t = s; t; t = t.parent) {
            if (t.kind === 'function' && t.node.id) { used.add(t.node.id.name); }
        }
        let n = 0;
        [...s.names.values()].filter((b) => !b.keep).sort((a, b) => b.ids.length - a.ids.length || a.ids[0].start - b.ids[0].start).forEach((b) => {
            do { b.to = nameAt(n++); } while (WORDS.has(b.to) || used.has(b.to));
            b.ids.forEach((id) => edits.push([id.start, id.end, b.to]));
        });
    }
    edits.sort((a, b) => a[0] - b[0]);
    const pieces = [];
    let from = 0;
    for (const [start, end, to] of edits) {
        pieces.push(tight.slice(from, start), to);
        from = end;
    }
    pieces.push(tight.slice(from));
    // (spoil: a test's hand in the shortened script, as the doc says)
    const short = spoil ? spoil(pieces.join('')) : pieces.join('');

    // Proof 1, by the same reading of the scopes: the shortened script's identifiers name the same variables, one
    // for one, a kept name as it was, a shortened one as it was given; and nothing but those names changed
    const fail = (why, at) => { throw new Error('compact: the script with its names shortened is another program: ' + why + ' near ' + JSON.stringify(short.slice(Math.max(0, at - 60), at + 60))); };
    const after = analyse(short);
    if (after.seen.length !== before.seen.length) { fail('other identifiers', 0); }
    const pairs = new Map(), back = new Map();
    before.seen.forEach(([node, b], i) => {
        const [now, c] = after.seen[i];
        if (!b !== !c) { fail('a name of the script\'s own and one that is not', now.start); }
        if (!b) {
            if (now.name !== node.name) { fail('a name the script does not declare changed', now.start); }
        } else if (now.name !== (b.keep ? b.name : b.to) || pairs.has(b) && pairs.get(b) !== c || back.has(c) && back.get(c) !== b) {
            fail('an identifier names another variable', now.start);
        } else {
            pairs.set(b, c);
            back.set(c, b);
        }
    });
    // (again: the tokens of the script without its spaces, read above)
    const is = [...acorn.tokenizer(short, { ecmaVersion: 5 })];
    if (again.length !== is.length) { fail('other tokens', 0); }
    again.forEach((t, i) => {
        if (t.label !== is[i].type.label || t.label !== 'name' && t.text !== short.slice(is[i].start, is[i].end)) { fail('a token changed', is[i].start); }
    });
    if (tight.split('\n').length !== short.split('\n').length) { fail('other lines', 0); }

    // Proof 2, by TypeScript's own binder, which knows nothing of the reading above: every one of those identifiers
    // resolves to the same declaration in both scripts (told apart by the order they are met in). Read as
    // TypeScript, not as JavaScript: there it takes exports, module and require for a module's by their names
    // alone, and a script that has a parameter of such a name reads as another once the name is shortened
    const bound = (text, seen) => {
        const file = ts.createSourceFile('script.ts', text, ts.ScriptTarget.ES5, true, ts.ScriptKind.TS);
        const host = {
            getSourceFile: (name) => name === 'script.ts' ? file : undefined, getDefaultLibFileName: () => 'lib.d.ts', writeFile: () => {}, getCurrentDirectory: () => '/',
            getCanonicalFileName: (name) => name, useCaseSensitiveFileNames: () => true, getNewLine: () => '\n', fileExists: (name) => name === 'script.ts', readFile: () => undefined
        };
        const checker = ts.createProgram(['script.ts'], { noLib: true, noResolve: true, target: ts.ScriptTarget.ES5, types: [] }, host).getTypeChecker();
        // (its identifiers by where they start, from one walk of the file)
        const ids = new Map();
        const walk = (node) => {
            if (node.kind === ts.SyntaxKind.Identifier) { ids.set(node.getStart(file), node); }
            ts.forEachChild(node, walk);
        };
        walk(file);
        return seen.map(([node]) => {
            const id = ids.get(node.start);
            if (!id) { fail('TypeScript reads no identifier', node.start); }
            return checker.getSymbolAtLocation(id) || null;
        });
    };
    const symbolsWas = bound(tight, before.seen), symbolsIs = bound(short, after.seen);
    const same = new Map(), sameBack = new Map();
    symbolsWas.forEach((a, i) => {
        const b = symbolsIs[i], at = after.seen[i][0].start;
        if (!a !== !b || a && (same.has(a) && same.get(a) !== b || sameBack.has(b) && sameBack.get(b) !== a)) { fail('TypeScript binds an identifier to another declaration', at); }
        if (a) {
            same.set(a, b);
            sameBack.set(b, a);
        }
    });
    return ascii(short);
}
