// Keeps the screensaver away while a video plays. LG's screensaver comes after a few minutes
// without a key press and blacks out everything but a playing video (OLED care). The TV first
// asks the apps registered with its power service, and one "no" keeps it away: the app says no
// while a picture runs; paused, or without video, it comes as usual. The TV keeps a
// registration after its app has gone (a second one under the same name is refused), so each
// start registers under a unique name and cancels it when the app closes. On Android nobody
// asks (nor on Samsung's Tizen): the app keeps the screen on while it is visible and a picture runs (checked every few seconds);
// paused, ended or on a page, the TV's own screensaver and sleep come as for any app.

import { Bridge, lunaCall, LunaReply } from './luna.js';
import { noteSaver } from './perf.js';
import { android, tizen } from './platform.js';

var POWER = 'luna://com.webos.service.tvpower/power/';
/** A unique name per start: the app's id (its folder, .../applications/<id>/index.html) and the time */
var CLIENT = ((/\/applications\/([^/]+)\//.exec(window.location.pathname) || [])[1] || 'meetube') + '.' + Date.now().toString(36);
/** Kept referenced: a bridge dropped too early is garbage-collected, and its replies with it */
var subscription: Bridge | null = null;
var answer: Bridge | null = null;

function call(method: string, params: object, reply: (message: string, data: LunaReply) => void): Bridge | null {
    return lunaCall(POWER + method, params, reply);
}

/** watching: true while a picture runs (called each time the TV wants to start the screensaver) */
export function initScreenSaver(watching: () => boolean): void {
    var shell = android();
    if (shell) {
        keepOnWhile(function (on) { shell!.keepScreenOn(on); }, watching);
        return;
    }
    var power = tizen() && tizen()!.power;
    if (power) {
        keepOnWhile(function (on) {
            try {
                if (on) {
                    power!.request('SCREEN', 'SCREEN_NORMAL');
                } else {
                    power!.release('SCREEN');
                }
            } catch (e) {
                noteSaver('power: ' + e);
            }
        }, watching);
        return;
    }
    subscription = call('registerScreenSaverRequest', { subscribe: true, clientName: CLIENT }, function (message: string, request: LunaReply) {
        noteSaver(message);
        if (request && request.timestamp !== undefined) {
            var ack = !watching();
            answer = call('responseScreenSaverRequest', { clientName: CLIENT, ack: ack, timestamp: request.timestamp }, function (reply: string) {
                noteSaver('ack ' + ack + ': ' + reply);
            });
        }
    });
    if (!subscription) {
        noteSaver('no PalmServiceBridge');
        return;
    }
    window.addEventListener('unload', function () {
        var open = [subscription, answer];
        for (var i = 0; i < open.length; i++) {
            var bridge = open[i];
            if (bridge && bridge.cancel) {
                bridge.cancel();
            }
        }
    });
}

/** The screen stays on while the app shows and a picture runs; otherwise Android's screensaver and sleep come as usual
 * (Settings › Screen off › Dim the screen still dims a paused video or a page before that, ui/dim.ts) */
function keepOnWhile(keep: (on: boolean) => void, watching: () => boolean): void {
    var was: boolean | null = null;
    var follow = function () {
        var on = !document.hidden && watching();
        if (on !== was) {
            was = on;
            keep(on);
            noteSaver('keep screen on: ' + on);
        }
    };
    document.addEventListener('visibilitychange', follow);
    setInterval(follow, 5000);
    follow();
}
