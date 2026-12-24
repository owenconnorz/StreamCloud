// The sign-in screen, laid out like YouTube's TV app: over YouTube's background,
// its wordmark, the title and explanation, and the phone sign-in on the left; on
// the right a QR code to yt.be/activate, the address, and the code to enter there
// (api/signin.ts). While shown, Google is polled until the code is entered; then
// the account is stored and done is called. An expired code is replaced; if
// Google gives none, OK asks again. YouTube's other ways (with the remote, a
// child account) are not offered. The look is the theme's (by-signin).

import { h, setShown, setSrc, setText } from '../core/dom.js';
import { tr } from '../core/i18n.js';
import { KEY } from '../core/keys.js';
import { takesPointer } from '../core/pointer.js';
import { dropped, problem, problemOf, quiet } from '../core/problems.js';
import { View } from '../core/view.js';
import { ACTIVATE, DeviceCode, deviceCode, keepAccount, Refused, signedIn, Tokens } from '../api/signin.js';
import { Identity } from '../api/youtube.js';
import { drawQr } from '../ui/qr.js';

var PICTURES = 'https://www.gstatic.com/';
/** The QR code's maximum side (layout px; ui/qr.ts) */
var QR_SIZE = 330;

export class SignInView implements View {
    el: HTMLElement;
    private qr: HTMLCanvasElement;
    /** The address the QR code holds */
    private scanned = 'https://' + ACTIVATE;
    private code: HTMLElement;
    private said: HTMLElement;
    private current: DeviceCode | null = null;
    private timer = 0;
    private shown = false;
    /** A code request is in flight */
    private asking = false;

    /** done: called with the signed-in account (stored where YouTube's TV app keeps accounts) */
    constructor(private done: (identity: Identity) => void) {
        this.el = h('div', 'by-signin');
        setShown(this.el, false);
        // A click is OK (a new code after a failure)
        takesPointer(this.el, function () { return {}; });
        var bg = this.el.appendChild(h('img', 'by-signin-bg')) as HTMLImageElement;
        setSrc(bg, PICTURES + 'ytlr/img/uni_tube_gradient_1280x720.jpg');
        var left = this.el.appendChild(h('div', 'by-signin-left')) as HTMLElement;
        var mark = left.appendChild(h('img', 'by-signin-wordmark')) as HTMLImageElement;
        setSrc(mark, PICTURES + 'youtube/img/branding/livingroom/youtube/wordmark/fullcolor_white_42_v3_2x.png');
        left.appendChild(h('div', 'by-signin-title', tr('Add your Google Account')));
        left.appendChild(h('div', 'by-signin-text', tr('With your own account, you can find all the videos and channels that you love, and no one else\'s')));
        left.appendChild(h('div', 'by-signin-way', tr('Sign in with your phone')));
        var right = this.el.appendChild(h('div', 'by-signin-right')) as HTMLElement;
        this.qr = right.appendChild(h('canvas', 'by-signin-qr')) as HTMLCanvasElement;
        // If the QR library fails to load, the address and code still show
        drawQr(this.qr, 'https://' + ACTIVATE, QR_SIZE).then(null, quiet('signin', 'the QR code was not drawn', 'warn'));
        right.appendChild(h('div', 'by-signin-small', tr('Scan QR code or go to')));
        right.appendChild(h('div', 'by-signin-big', ACTIVATE));
        right.appendChild(h('div', 'by-signin-small', tr('Enter the code')));
        this.code = right.appendChild(h('div', 'by-signin-code')) as HTMLElement;
        this.said = right.appendChild(h('div', 'by-signin-small')) as HTMLElement;
    }

    /** Told when it shows (true) or hides (main.ts: the look it is drawn in) */
    onShown: ((on: boolean) => void) | null = null;

    show(): void {
        if (this.onShown) {
            this.onShown(true);
        }
        this.shown = true;
        setShown(this.el, true);
        // A code is on its way: polling starts when it arrives
        if (this.asking) {
            return;
        }
        if (this.current && Date.now() < this.current.ends) {
            setText(this.code, this.current.user);
            this.wait();
        } else {
            this.newCode();
        }
    }

    hide(): void {
        this.shown = false;
        clearTimeout(this.timer);
        setShown(this.el, false);
        if (this.onShown) {
            this.onShown(false);
        }
    }

    setFocused(): void {
        // The single sign-in option is always focused
    }

    onKey(code: number): boolean {
        if (code === KEY.OK && !this.current && !this.asking) {
            this.newCode();
        }
        return code !== KEY.BACK && code !== KEY.LEFT;
    }

    /** Gets a new code from Google, shows it, then polls (say: why a new one, shown with it) */
    private newCode(say?: string): void {
        var self = this;
        clearTimeout(this.timer);
        this.current = null;
        this.asking = true;
        setText(this.code, '');
        setText(this.said, say || '');
        deviceCode().then(function (c) {
            self.asking = false;
            self.current = c;
            setText(self.code, c.user);
            // The QR code leads to where Google says the code is entered (its own page, in the phone's browser). The
            // short address beside it is YouTube's: a phone's YouTube app takes YouTube's links, and one that has no
            // screen for this one showed nothing (seen 2026-11-30: the code had to be typed into a browser by hand)
            if (c.url && c.url !== self.scanned) {
                self.scanned = c.url;
                drawQr(self.qr, c.url, QR_SIZE).then(null, quiet('signin', 'the QR code was not drawn', 'warn'));
            }
            if (self.shown) {
                self.wait();
            }
        }, function (e: unknown) {
            // (what the viewer met, with what Google or the line answered)
            dropped('signin', 'Google gave no code', e, 'err');
            self.asking = false;
            setText(self.said, tr('Google gave no code. Press OK to try again.'));
        });
    }

    /** Polls Google after its interval for whether the code was entered (expired: gets a new one) */
    private wait(): void {
        var self = this;
        var c = this.current as DeviceCode;
        clearTimeout(this.timer);
        this.timer = setTimeout(function () {
            if (!self.shown || self.current !== c) {
                return;
            }
            // In the background: nothing asked (left open, it polled for days); again once back
            if (document.hidden) {
                self.wait();
                return;
            }
            if (Date.now() >= c.ends) {
                self.newCode();
                return;
            }
            signedIn(c).then(function (got) {
                if (self.current !== c) {
                    return;
                }
                var refused = (got as Refused).refused;
                if (got === 'waiting' || got === 'slower') {
                    // Google asked to slow down: five seconds more between polls
                    c.every += got === 'slower' ? 5000 : 0;
                    if (self.shown) {
                        self.wait();
                    }
                } else if (refused) {
                    // Google ended the code: said with the new one (a new code in silence, after the phone said
                    // "linked", told nobody what Google had answered)
                    // (a code that ran out while nobody entered it is no failure; the others are what the viewer met)
                    problem(refused === 'expired_token' ? 'warn' : 'err', 'signin', 'Google answered ' + refused + ': a new code',
                        'OAuth error ' + refused + ((got as Refused).description ? ' · ' + (got as Refused).description : ''));
                    if (self.shown) {
                        self.newCode(tr('Google did not accept the code ({1}). Here is a new one.', refused));
                    }
                } else {
                    // Stored even if Back was pressed meanwhile (Google returns a code's sign-in only once)
                    self.current = null;
                    setText(self.said, tr('Signing in …'));
                    keepAccount(got as Tokens).then(self.done, function (e: { status?: number }) {
                        // (what the viewer met: an error; with YouTube's status, where it answered)
                        problemOf('err', 'signin', 'the sign-in was not taken, the account not named', e);
                        setText(self.said, tr('YouTube did not take the sign-in. Press OK to try again.') + (e && e.status ? ' (' + e.status + ')' : ''));
                    });
                }
            }, function (e: unknown) {
                // No answer: poll again
                dropped('signin', 'the sign-in code\'s poll got no answer', e, 'warn');
                if (self.shown && self.current === c) {
                    self.wait();
                }
            });
        }, c.every) as unknown as number;
    }
}
