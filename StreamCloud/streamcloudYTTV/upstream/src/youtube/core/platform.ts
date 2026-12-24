// Device integration shared by the apps: webOS (LG TVs), or the Android app
// around the page (android/: Google TV, Android TV), which exposes its calls
// on the page as window.MeeTubeAndroid.

/** The Android app's calls (MainActivity.java under android/) */
export interface AndroidShell {
    /** Leave the app: the launcher shows, the app stays ready behind it */
    exit(): void;
    /** The YouTube address another app opened the app with, once ('' none): main.ts openLink */
    link?(): string;
    /** The device has a small window for a video (android/effects.ts), the viewer's choice of it, and it now */
    canPip?(): boolean;
    pipOnHome?(on: boolean): void;
    pip?(): void;
    /** Home keeps a playing video's sound on (Settings › Playback › Background audio) */
    playOnHome?(on: boolean): void;
    /** The device's kind of processor ("arm64-v8a"). */
    abi?(): string;
    /** The accounts MeeTube TV 1.x left in this app's files, as it wrote them ('' none): api/oldapp.ts */
    oldAccounts?(): string;
    /** MeeTube TV 1.x's sidebar as it wrote it, every profile's joined by %FILE% ('' none): api/oldapp.ts */
    oldSidebar?(): string;
    /** The shell's media networks passed over and its connections kept, let go: as a start of the app has them
     * (own-player.ts runAnew). Missing in shells built before it */
    netAnew?(): void;
    /** Keep the screen on (no screensaver) while true */
    keepScreenOn(on: boolean): void;
    /** Starts Android's speech recognition; what was said goes to
     * window.meetubeHeard. False: the device has none */
    listen(): boolean;
    /** Listening in the app (the device's speech service), its progress told (window.meetubeListening); else as listen */
    listenHere(): boolean;
    stopListening(): void;
    canListen(): boolean;
    /** True when the TV runs at this refresh rate, or switches to it (only
     * when Google TV is set to always match the content's rate: the switch
     * blanks the screen a moment); 0: the TV's own rate again (shells built
     * before it: false) */
    preferFrameRate(hz: number, always: boolean): boolean;
    /** Whether a decoder here plays this video codec (avc1, vp9, av01) at
     * this size and frame rate (0: any): what decides the sizes this device
     * gets (api/streams.ts supported); AV1, and past 1080 lines any codec,
     * only in hardware. Missing in shells built before it */
    decodes?(codec: string, width: number, height: number, fps: number): boolean;
    /** The HDR ranges the screen shows in its mode now, commas between: hdr10, hlg, hdr10+, dv ('' none, and before
     * Android 7.0). Missing in shells built before it */
    hdrTypes?(): string;
    /** The screen's lines: the largest of its display modes' short sides (the UI often runs at 1080p on a 4K TV).
     * Missing in shells built before it */
    screenHeight?(): number;
    /** Whether a hardware decoder here plays this video codec (vp9, av01) in HDR, in range eotf (smpte2084: HDR10,
     * arib-std-b67: HLG; its 10-bit profile for that range), at this size and frame rate (0: any). Missing in shells
     * built before it */
    decodesHdr?(codec: string, eotf: string, width: number, height: number, fps: number): boolean;
    /** The device's maker, model and Android version. Missing in shells
     * built before it */
    device?(): string;
    /** Android's release version alone: "14". Missing in shells built
     * before it */
    osVersion?(): string;
    /** The logos the app can show on the home screen, their ids (ui/logo.ts)
     * with commas between ('' none). Missing in shells built before it */
    homeLogos?(): string;
    /** Asks for the logo of this id on the home screen: it shows there once
     * the app is off the screen. False: the shell has none of that id.
     * Missing in shells built before it */
    setHomeLogo?(id: string): boolean;
    /** The display's mode as JSON: hz (now), width and height (the mode's), rates (the modes' at that size), match
     * (Android's match-content-frame-rate choice: never, seamless, always), asked (the rate the app's window asks
     * for, 0 none); a field the device does not tell is left out. Missing in shells built before it */
    display?(): string;
    /** Android's own keyboard for the text field that has the focus (shown), or put away. Missing in shells built
     * before it, which bring none */
    keyboard?(shown: boolean): void;
    /** A key the page keeps, as now stored (null: removed), into the page's second copy, which a power cut cannot
     * break (core/store.ts); kept: that copy as JSON, each key with its value. Each asks the key the shell gave the
     * page in its address (#), which no frame of another site can read: without it nothing is kept and the copy is
     * empty. Missing in shells built before it */
    keep?(key: string, value: string | null, token: string): void;
    kept?(token: string): string;
    /** The settings in a file of the device's (api/backup.ts): text written as a new backup, the newest one looked for,
     * Android's screen that lets the app see all files and then the newest looked for; each with the page's key, as keep.
     * How it went to window.meetubeBackup(state, text): 'saved' (where), 'found' (its text), 'none', 'hidden' (there may
     * be some the app may not see), 'denied', 'failed' (why). Missing in shells built before it */
    backup?(text: string, token: string): void;
    findBackup?(token: string): void;
    seeFiles?(token: string): void;
    /** Videos kept on the device (api/downloads.ts), each call with the page's key, as keep: one fetched (its formats and
     * their addresses, in JSON; '' taken, 'space', 'failed'), all of them as JSON, and one let go. Every change to
     * window.meetubeDownloads(all). Missing in shells built before it */
    download?(video: string, token: string): string;
    downloads?(token: string): string;
    removeDownload?(id: string, token: string): void;
    /** The buttons the remote's codes and the web view's do not name that reach the page: while asking (a shortcut's
     * button is asked for: Settings › Shortcuts) every one but the system's own, else those of codes (those with a
     * shortcut, commas between), as api/shortcuts.ts ANDROID_KEY + its Android key code, or SCAN_KEY + its scan code
     * where Android knows no key for it. Missing in shells built before it */
    takeKeys?(asking: boolean, codes: string): void;
    /** Android's name of a key code (KeyEvent.keyCodeToString: "KEYCODE_MEDIA_RECORD"; a number for one it does not
     * name). Missing in shells built before it */
    keyCodeName?(key: number): string;
    /** MeeTube's cards on the TV's home screen made these (api/home-cards.ts), in JSON: each its kind ('continue', 'next',
     * 'new', 'later'), the video's id, title, channel and line (channel, views, date), where it stopped and its length (s), when it was made one (ms);
     * for Android TV's Play Next (Android 8+) or the recommendation row before (android/.../HomeCards.java), written by
     * the shell off the page's thread. Missing in shells built before it */
    homeCards?(cards: string): void;
    /** MeeTube's own rows on the TV's home screen made these (api/home-rows.ts), in JSON: each its key (what it opens: the
     * section 'subscriptions' or 'home', or a page's browse id), its name and its videos (id, title, channel, line, length
     * in s), or gone for one the viewer took away; Android TV 8+'s
     * app channels (android/.../HomeCards.java rows), written off the page's thread. Missing in shells built before it */
    homeRows?(rows: string): void;
    /** The page the shell runs with no screen to ask for the home screen's rows anew (home-job.ts) has done: the shell
     * lets it go (failed: what its requests that failed said, '' none, for Android's log); and the rows the home
     * screen shows, their keys as JSON. Only that page's shell has them */
    jobDone?(failed: string): void;
    rowsOnScreen?(): string;
    /** What a card or a row's name on the home screen was opened with, "watch <id> <seconds>" or "page <key>", once
     * ('' none). Missing in shells built before it */
    homeLink?(): string;
}

/** webOS TV 1.x-2.x's old engine: promise.js stood in for its Promise and marked it (never where the engine names its
 * Chrome: webOS 3 and later, Android; nor without a page: the tests) */
export function oldEngine(): boolean {
    return typeof window !== 'undefined' && !!(window as unknown as { meetubeOldEngine?: boolean }).meetubeOldEngine && !/Chrome\//.test(navigator.userAgent);
}

/** A browser that tells its TV of a video's new place late: not as the page moves it but at a look of its own every
 * 0.4 s, at every second step of the video's time, and only while the page's thread is free (Chrome 38, webOS 3.x:
 * measured on the 2017 LG by the TV's own messages, 2026-12-21; nothing the page does makes it sooner) */
export function placesLate(): boolean {
    return /Chrome\/38\./.test(navigator.userAgent) && !android();
}

/** The Android app around the page, or null (webOS, a browser) */
export function android(): AndroidShell | null {
    return (window as unknown as { MeeTubeAndroid?: AndroidShell }).MeeTubeAndroid || null;
}

/** The Android app's own video layer as its script named it on the page (MeeTubeNative), or undefined: webOS, an APK
 * built without it, or before that script ran. The one place that reads it: player/engine.ts nativeHook gives it its
 * type, api/streams.ts asks only whether it is there */
export function nativeLayer(): unknown {
    return (window as unknown as { MeeTubeNative?: unknown }).MeeTubeNative;
}

/** What the app uses of Samsung's own TV API (Tizen) */
export interface Tizen {
    application: { getCurrentApplication(): { exit(): void } };
    power?: { request(resource: string, state: string): void; release(resource: string): void };
    tvinputdevice?: { registerKey(name: string): void };
}

/** Samsung's API, or null on any other TV */
export function tizen(): Tizen | null {
    return (window as unknown as { tizen?: Tizen }).tizen || null;
}

/** Phones find the app by casting on the same network: LG's DIAL server answers for it; the others have none */
export function foundOnNetwork(): boolean {
    return !android() && !tizen();
}

/** The device can turn speech into text (Android with speech recognition) */
export function canListen(): boolean {
    var shell = android();
    return !!shell && shell.canListen();
}

/** What the user says, as text (Android's speech recognition); false when nothing can listen here. With told: by the
 * device's speech service in the app, how it goes told as it goes ('ready' listening now, 'speech' speech begun or
 * ended, 'partial' with the words so far, 'over' the voice screen over the app instead, 'denied' the same for the app's
 * microphone refused, 'nothing' nothing heard, 'error', 'end' stopped: the app left), its voice screen over the app
 * where it has no such service, its microphone was refused or the service failed before it listened; without: that
 * voice screen (issue #24: it fails on an NVIDIA Shield) */
export function listen(heard: (text: string) => void, told?: (state: string, text: string) => void): boolean {
    var shell = android();
    if (!shell) {
        return false;
    }
    var w = window as unknown as { meetubeHeard?: (text: string) => void; meetubeListening?: ((state: string, text: string) => void) | null };
    w.meetubeHeard = heard;
    w.meetubeListening = told || null;
    return told ? shell.listenHere() : shell.listen();
}

/** The listening in the app stopped: nothing more is told of it */
export function stopListening(): void {
    var shell = android();
    var w = window as unknown as { meetubeHeard?: ((text: string) => void) | null; meetubeListening?: unknown };
    w.meetubeHeard = null;
    w.meetubeListening = null;
    if (shell) {
        shell.stopListening();
    }
}

/** Pictures at this refresh rate, where the TV lets the app ask (Android:
 * Google TV keeps its own rate unless the user lets apps switch it; webOS
 * follows the picture by itself). always: switched whatever the TV's own
 * setting says (Settings > Playback > Auto frame rate on) */
export function preferFrameRate(hz: number, always?: boolean): void {
    var shell = android();
    if (shell) {
        shell.preferFrameRate(hz, !!always);
    }
}

/** Leave the app the way the remote's Back does: webOS shows what was before */
export function exitApp(): void {
    var shell = android();
    var ps = (window as unknown as { PalmSystem?: { platformBack?: () => void } }).PalmSystem;
    if (shell) {
        shell.exit();
    } else if (ps && ps.platformBack) {
        ps.platformBack();
    } else if (tizen()) {
        tizen()!.application.getCurrentApplication().exit();
    } else {
        window.close();
    }
}

/** The pointer's events never reach the app's elements (no native focus, text selection, scrolling or dragging):
 * core/pointer.ts takes them (its own listeners on document still get them) */
export function ignorePointer(): void {
    var events = ['mousemove', 'mousedown', 'mouseup', 'click', 'dblclick', 'mousewheel', 'wheel', 'contextmenu', 'mouseover',
        'mouseout', 'selectstart', 'dragstart'];
    var swallow = function (e: Event) {
        e.stopPropagation();
        e.preventDefault();
    };
    for (var i = 0; i < events.length; i++) {
        document.addEventListener(events[i], swallow, true);
    }
}
