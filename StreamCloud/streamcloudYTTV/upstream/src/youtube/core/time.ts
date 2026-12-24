// Time helpers. No toLocale*String: on Chrome 38 every such call builds a new
// formatter (~10 ms).

import { tr } from './i18n.js';

/** n as two digits */
export function pad2(n: number): string {
    return n < 10 ? '0' + n : String(n);
}

/** Whether the times of day are written in 12 hours (Settings › Screens › Time format: api/prefs.ts clock12), as
 * main.ts tells it: the profile's setting read at every time written, so another profile's or a new choice holds at
 * once (none told: 24 hours) */
var twelveBy: () => boolean = function () { return false; };

/** Where twelveHour reads the setting from (main.ts) */
export function readTwelveHour(by: () => boolean): void {
    twelveBy = by;
}

/** Whether the times of day are written in 12 hours with AM and PM */
export function twelveHour(): boolean {
    return twelveBy();
}

/** The hour as the clocks write it before the minutes: "09", or in 12 hours (twelve) "9" (1-12) */
export function hourText(hours: number, twelve: boolean): string {
    return twelve ? String(hours % 12 || 12) : pad2(hours);
}

/** AM or PM of an hour 0-23 alone, as each language writes it (beside a clock's digits) */
export function halfOfDay(hours: number): string {
    return hours < 12 ? tr('AM') : tr('PM');
}

/** A time of day as the clocks write it: "13:05", or in 12 hours (twelve) "1:05 PM" (AM or PM before it where a
 * language writes it so: "午後1:05") */
export function timeOfDay(hours: number, minutes: number, twelve: boolean): string {
    var time = hourText(hours, twelve) + ':' + pad2(minutes);
    return !twelve ? time : hours < 12 ? tr('{1} AM', time) : tr('{1} PM', time);
}

/** The device's own time of day for an instant, as the clocks write it (timeOfDay) */
export function localClock(ms: number): string {
    var d = new Date(ms);
    return timeOfDay(d.getHours(), d.getMinutes(), twelveHour());
}

/** The minute of the device's own day at an instant (0 at midnight) */
export function minuteOf(ms: number): number {
    var d = new Date(ms);
    return d.getHours() * 60 + d.getMinutes();
}

/** The device's own "hh:mm" (with seconds: "hh:mm:ss") for an instant in 24 hours whatever the clocks show: the app's
 * notes of what happened (Settings › About › Error log, a stream's state), read beside other logs */
export function clock24(ms: number, seconds?: boolean): string {
    var d = new Date(ms);
    return pad2(d.getHours()) + ':' + pad2(d.getMinutes()) + (seconds ? ':' + pad2(d.getSeconds()) : '');
}

/** The device's own day and month "dd.mm." for an instant */
export function dayMonth(ms: number): string {
    var d = new Date(ms);
    return pad2(d.getDate()) + '.' + pad2(d.getMonth() + 1) + '.';
}

/** A duration as 1:05:09 or 5:09 */
export function clock(seconds: number): string {
    var s = Math.max(0, Math.floor(seconds || 0));
    var hours = Math.floor(s / 3600);
    var min = Math.floor(s / 60) % 60;
    return (hours ? hours + ':' + pad2(min) : String(min)) + ':' + pad2(s % 60);
}

/** "21:55" from "2026-10-21T21:55:00+02:00" (the time as written, no conversion) */
export function clockFromLocalIso(iso: string | undefined): string {
    return iso && iso.length >= 16 ? iso.substr(11, 5) : '';
}

/** 0..1 of how far now is between start and end */
export function progress(startMs: number, endMs: number, nowMs: number): number {
    if (!(endMs > startMs)) {
        return 0;
    }
    var p = (nowMs - startMs) / (endMs - startMs);
    return p < 0 ? 0 : p > 1 ? 1 : p;
}

/** YYYY-MM-DD of an instant in UTC */
export function utcDate(ms: number): string {
    var d = new Date(ms);
    return d.getUTCFullYear() + '-' + pad2(d.getUTCMonth() + 1) + '-' + pad2(d.getUTCDate());
}

/** Tries made by itself after a failure, with an end: the first firstMs after it began, each next one twice as long
 * after the one before (maxMs at most), and no more than `most` of them until it begins anew */
export class Retries {
    private made = 0;
    private next = 0;

    constructor(private firstMs: number, private maxMs: number, private most: number) {}

    /** Whether a try is due now (not counted: tried) */
    due(now: number): boolean {
        if (!this.next) {
            this.next = now + this.firstMs;
        }
        return this.made < this.most && now >= this.next;
    }

    /** A try was made now */
    tried(now: number): void {
        this.made++;
        this.next = now + Math.min(this.maxMs, this.firstMs * Math.pow(2, this.made));
    }

    /** Begins anew (it worked, the viewer acted, the network came back, another thing is tried) */
    anew(): void {
        this.made = 0;
        this.next = 0;
    }

    /** How long from now the next try is due (0: now; -1: no more until it begins anew) */
    wait(now: number): number {
        return this.made >= this.most ? -1 : Math.max(0, this.next - now);
    }

    /** How many tries were made since it began */
    get count(): number {
        return this.made;
    }
}

/** A cap on how often something is done: at most max times within any ms */
export class Rate {
    private times: number[] = [];

    constructor(private max: number, private ms: number) {}

    /** Whether one more may be done now (counted if so) */
    take(): boolean {
        var now = Date.now();
        var ms = this.ms;
        this.times = this.times.filter(function (at) { return now - at < ms; });
        if (this.times.length >= this.max) {
            return false;
        }
        this.times.push(now);
        return true;
    }

    /** How many are counted (within ms of the last take) */
    get count(): number {
        return this.times.length;
    }

    /** Counts none any more */
    clear(): void {
        this.times = [];
    }
}
