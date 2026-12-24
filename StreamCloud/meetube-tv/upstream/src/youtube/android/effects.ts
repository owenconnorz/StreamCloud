// What the Android app's own video layer (NativeVideo.java, Effects.java) adds to a video: the sound effects (the TV's
// equalizer, with MeeTube's Bass boost beside its presets, and Spatial sound) and the small window (Picture in
// picture). The shell keeps the choices; the page says them at the app's start and at every change. A page without
// the layer (webOS, a browser, an Android before 7.0) has none.

import { android, nativeLayer } from '../core/platform.js';
import { prefs } from '../api/prefs.js';

interface EffectsShell {
    effects?(equalizer: number, spatial: number, boost: number): void;
    buffer?(size: number): void;
    presets?(): string;
}

/** The equalizer's choices besides the TV's presets (0, 1, ...) */
export const EQ_OFF = -1;
export const EQ_BASS_BOOST = -2;

function shell(): EffectsShell | null {
    return (window as unknown as { MeeTubeVideo?: EffectsShell }).MeeTubeVideo || null;
}

/** The shell can play the effects, and plays the videos itself (a video in the web view's own player has none) */
export function effectsWork(): boolean {
    var s = shell();
    return !!s && typeof s.effects === 'function' && !!nativeLayer();
}

/** The choices in Settings, said to the shell */
export function applyEffects(): void {
    var s = shell();
    if (s && typeof s.effects === 'function') {
        s.effects(prefs().equalizer, prefs().spatial, prefs().volumeBoost);
    }
}

/** How much the shell's player loads ahead (Settings > Playback > Buffer size), said to the shell */
export function applyBuffer(): void {
    var s = shell();
    if (s && typeof s.buffer === 'function') {
        s.buffer(prefs().bufferSize);
    }
}

/** The TV's equalizer presets' names (none: this TV has no equalizer) */
export function equalizerPresets(): string[] {
    var s = shell();
    try {
        return s && typeof s.presets === 'function' ? JSON.parse(s.presets()) as string[] : [];
    } catch (e) {
        return [];
    }
}

/** The small window is there to use: the device has one (Android 8.0 and up) and the shell plays the videos */
export function pipWorks(): boolean {
    var a = android();
    return !!a && typeof a.canPip === 'function' && a.canPip() && effectsWork();
}

/** The viewer's choice, said to the shell: a video on the whole screen goes on in the window as Home is pressed */
export function applyPip(): void {
    var a = android();
    if (a && typeof a.pipOnHome === 'function') {
        a.pipOnHome(prefs().pip);
    }
    if (a && typeof a.playOnHome === 'function') {
        a.playOnHome(prefs().backgroundAudio);
    }
}

/** The video goes into the window now */
export function enterPip(): void {
    var a = android();
    if (a && typeof a.pip === 'function') {
        a.pip();
    }
}
