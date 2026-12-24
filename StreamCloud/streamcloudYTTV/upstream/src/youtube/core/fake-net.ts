// Tests on a TV (window.__meetube.fakeNet, debug.ts): the player's requests answered as a line that is down, or a YouTube
// that fails or refuses, would answer them. Nothing is replaced or wrapped: each request asks here as it is made, and
// is a real one unless a mode is set, so fakeNet('') is all it takes to have every request real again. A video's
// media requests (dash.ts, live-engine.ts, sabr-engine.ts, drm-engine.ts: fakedRequest), its streams requests by both methods
// (api/streams.ts: fakedStreams; the guest's /player reply itself: fakedPlayer) and the line's probe
// (player/networks.ts: fakedProbe) ask; the app's other requests (its screens, the sign-in) never do. Beside a mode, the guest's media requests (dash.ts) may be refused past a point
// in the video (fakeCut), as YouTube's media server refused a viewer's line past about a minute of each video (an LG
// 32LJ600B, 2026-12-09: HTTP 403 at 61.3 s of content, new URLs refused again there; api/streams.ts guestCut).

/** What is faked: '' nothing; 'offline': no request gets an answer; 'youtube': the line answers (the probe is asked
 * for real), media and streams requests with HTTP 503 (YouTube's trouble); '403': the same with HTTP 403 (YouTube
 * refusing this player); 'refuse': YouTube refuses the video's streams to this player, by both methods, as it does
 * for a video only its own player plays; 'bot': YouTube's bot check refuses the guest's streams requests (their
 * /player reply, so the app meets it as it meets the real one: fakedPlayer), the account's and all media real;
 * 'media403': media requests alone answered HTTP 403, the streams requests real (a media address refused while
 * /player answers: the renewal in place, own-player.ts renewInPlace, gets new addresses; YouTube's media server
 * refusing a while, as the big run's F1 did to its web player) */
export type FakeMode = '' | 'offline' | 'youtube' | '403' | 'refuse' | 'bot' | 'media403';

var MODES = ['offline', 'youtube', '403', 'refuse', 'bot', 'media403'];
/** A faked request is answered this long after it is sent (ms), as one that fails fast is */
var FAKE_MS = 300;
var mode: FakeMode = '';
/** The guest's media requests for bytes from this far into a video on are refused (s; -1: none: fakeCut) */
var cutFrom = -1;

/** Sets what is faked from now on ('' or a mode not known: nothing); returns the mode set */
export function fakeNet(to?: string): FakeMode {
    mode = (MODES.indexOf(to || '') >= 0 ? to : '') as FakeMode;
    return mode;
}

export function fakedNet(): FakeMode {
    return mode;
}

/** From now on the guest's media requests (dash.ts) for bytes from s seconds into a video on are answered HTTP 403, as
 * a line refused past a point is answered (none, or below 0: all real again); returns the point set (-1: none) */
export function fakeCut(s?: number): number {
    cutFrom = typeof s === 'number' && s >= 0 ? s : -1;
    return cutFrom;
}

/** A guest's media request for bytes from t (s) into its video in place of a real one: HTTP 403 where fakeCut says so
 * (null: none faked; a mode, fakedRequest, goes first) */
export function fakedCut(t: number): XMLHttpRequest | null {
    return cutFrom >= 0 && t >= cutFrom ? fakeRequest(403) : null;
}

/** A media request in place of a real one (null: none faked, the caller makes its own): it goes nowhere, and FAKE_MS
 * after it is sent gets no answer ('offline': its error) or HTTP 503 or 403 ('youtube', '403', 'media403': its load),
 * told to its handlers and listeners as an XMLHttpRequest tells them; aborted before, its abort */
export function fakedRequest(): XMLHttpRequest | null {
    var status = MEDIA[mode];
    return status === undefined ? null : fakeRequest(status);
}

/** What a media request gets in each mode that fakes it (0: no answer) */
var MEDIA: { [mode: string]: number } = { offline: 0, youtube: 503, '403': 403, media403: 403 };

/** A request that goes nowhere and FAKE_MS after it is sent gets HTTP status (0: no answer, its error) */
function fakeRequest(status: number): XMLHttpRequest {
    var heard: { [type: string]: ((e: unknown) => void)[] } = {};
    var timer = 0;
    var none = function (): void { return undefined; };
    var tell = function (type: string): void {
        var e = { type: type, target: xhr, loaded: 0, total: 0, lengthComputable: false };
        var own = xhr['on' + type];
        if (typeof own === 'function') {
            own.call(xhr, e);
        }
        (heard[type] || []).slice().forEach(function (f) { f.call(xhr, e); });
    };
    var xhr: any = {
        status: 0,
        readyState: 0,
        response: null,
        responseText: '',
        responseType: '',
        timeout: 0,
        open: function (): void { xhr.readyState = 1; },
        setRequestHeader: none,
        overrideMimeType: none,
        getResponseHeader: function (): null { return null; },
        addEventListener: function (type: string, f: (e: unknown) => void): void {
            (heard[type] = heard[type] || []).push(f);
        },
        removeEventListener: function (type: string, f: (e: unknown) => void): void {
            heard[type] = (heard[type] || []).filter(function (one) { return one !== f; });
        },
        send: function (): void {
            timer = setTimeout(function () {
                timer = 0;
                xhr.readyState = 4;
                xhr.status = status;
                tell(status ? 'load' : 'error');
                tell('loadend');
            }, FAKE_MS) as unknown as number;
        },
        abort: function (): void {
            if (timer) {
                clearTimeout(timer);
                timer = 0;
                xhr.readyState = 4;
                tell('abort');
                tell('loadend');
            }
        }
    };
    return xhr as XMLHttpRequest;
}

/** What a failure a moment from now rejects with */
function failing<T>(e: T): Promise<never> {
    return new Promise<never>(function (_ok, fail) {
        setTimeout(function () { fail(e); }, FAKE_MS);
    });
}

/** A video's streams request in place of a real one (null: none faked): rejected as api/streams.ts rejects one that
 * got no answer ('offline'), an HTTP 503 ('youtube') or 403 ('403'), or YouTube's refusal of the video to this player
 * ('refuse') */
export function fakedStreams(): Promise<never> | null {
    return mode === 'offline' ? failing({ status: 'HTTP', reason: 'network error' }) :
        mode === 'youtube' ? failing({ status: 'HTTP', reason: 'HTTP 503' }) :
        mode === '403' ? failing({ status: 'HTTP', reason: 'HTTP 403' }) :
        mode === 'refuse' ? failing({ status: 'UNPLAYABLE', reason: 'refused for a test' }) : null;
}

/** The guest's /player reply in place of a real one (null: none faked): YouTube's bot check's refusal ('bot'), which
 * it gives for every video alike while it lasts. A reply, not a failure: api/streams.ts reads it as it reads
 * YouTube's own (asked once more with a new visitor id, learned where the check is known) */
export function fakedPlayer(): Promise<{ playabilityStatus: { status: string; reason: string } }> | null {
    return mode !== 'bot' ? null : new Promise(function (ok) {
        setTimeout(function () { ok({ playabilityStatus: { status: 'LOGIN_REQUIRED', reason: 'Sign in to confirm you\u2019re not a bot' } }); }, FAKE_MS);
    });
}

/** The line's probe in place of a real one (null: none faked, also where the line is faked to answer): rejected as
 * core/http.ts rejects a request that got no answer ('offline') */
export function fakedProbe(): Promise<never> | null {
    return mode === 'offline' ? failing({ status: 0, url: '', message: 'network error', body: '' }) : null;
}
