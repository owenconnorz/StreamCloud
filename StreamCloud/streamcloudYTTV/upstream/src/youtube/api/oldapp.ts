// MeeTube TV 2 installs over MeeTube TV 1.x (the same app), whose signed-in accounts stay in the app's files:
// global_prefs/media_service_account_data, accounts split by %AR% and each one's fields by %OB% (id, name, picture,
// selected, refresh token, email, ...). Those refresh tokens come from the same TV client this app signs in with, so
// the account carries over without a new code: each is exchanged for an access token and stored as a sign-in made
// here (api/signin.ts keepAccount). Done once: a token Google no longer accepts is skipped, never asked again.

import { android } from '../core/platform.js';
import { RailPin } from './prefs.js';
import { problemOf } from '../core/problems.js';
import { load, save } from '../core/store.js';
import { keepAccount } from './signin.js';
import { Identity, oauth } from './youtube.js';

export interface OldAccount {
    name: string;
    token: string;
    selected: boolean;
}

var DONE_KEY = 'youtube.oldAccounts';

/** The accounts in 1.x's file with a token, the selected one last (the one that is used after) */
export function oldAccountsOf(text: string): OldAccount[] {
    var list: OldAccount[] = [];
    var specs = (text || '').split('%AR%');
    for (var i = 0; i < specs.length; i++) {
        var fields = specs[i].split('%OB%');
        var token = fields[4];
        if (token && token !== 'null' && token.replace(/\s/g, '')) {
            list.push({ name: fields[1] && fields[1] !== 'null' ? fields[1] : '', token: token, selected: fields[3] === 'true' });
        }
    }
    return list.filter(function (a) { return !a.selected; }).concat(list.filter(function (a) { return a.selected; }));
}

/** One old account taken (null: Google no longer accepts its sign-in); rejects when no answer came (try again later) */
function take(account: OldAccount): Promise<Identity | null> {
    return oauth('/o/oauth2/token', { refresh_token: account.token, grant_type: 'refresh_token' }, true, 0).then(function (r) {
        if (r.status === 200 && r.reply && r.reply.access_token) {
            return keepAccount({ access: r.reply.access_token, refresh: account.token, life: (+r.reply.expires_in || 3600) * 1000 });
        }
        if (r.status === 400 || r.status === 401) {
            problemOf('warn', 'signin', 'an account from the old app is no longer signed in', { status: r.status, body: r.text });
            return null;
        }
        throw { status: r.status, body: r.text, message: 'Google gave no answer (' + r.status + ')' };
    });
}

/** Whether there are accounts from the old app still to take */
export function oldSignInWaits(): boolean {
    var shell = android();
    return !!shell && !!shell.oldAccounts && !load<boolean>(DONE_KEY);
}

/** Takes the old app's accounts, once (resolves to the one to use: null if none came over). A failed attempt (no
 * network) is made again at the next start. */
export function takeOldSignIn(): Promise<Identity | null> {
    var shell = android();
    if (!oldSignInWaits() || !shell || !shell.oldAccounts) {
        return Promise.resolve(null);
    }
    var list = oldAccountsOf(shell.oldAccounts());
    var used: Identity | null = null;
    var chain: Promise<void> = Promise.resolve();
    list.forEach(function (account) {
        chain = chain.then(function () {
            return take(account).then(function (identity) {
                if (identity) {
                    used = identity;
                }
            });
        });
    });
    return chain.then(function () {
        save(DONE_KEY, true);
        return used;
    });
}

// 1.x's sidebar: app_prefs/<profile>_sidebar_data, its entries, the first screen and Settings shown split by %OB%; the
// entries by %AR%, each one's fields by &vi; (id, category, title, videoId, -, playlistId, channelId, ...). A playlist or a
// channel added there comes over as one's own entry in the sidebar (Prefs.railPins), once.

var PINS_KEY = 'youtube.oldSidebar';

/** The playlists and channels in 1.x's sidebar files (each profile's), each once */
export function oldPinsOf(text: string): RailPin[] {
    var list: RailPin[] = [];
    var seen: { [id: string]: boolean } = {};
    var field = function (fields: string[], n: number): string {
        return fields[n] && fields[n] !== 'null' ? fields[n] : '';
    };
    (text || '').split('%FILE%').forEach(function (file) {
        file.split('%OB%')[0].split('%AR%').forEach(function (spec) {
            var fields = spec.split('&vi;');
            var title = field(fields, 2);
            var playlist = field(fields, 5);
            var channel = field(fields, 6);
            var id = playlist ? 'VL' + playlist : channel.indexOf('UC') === 0 ? channel : '';
            if (id && title && !seen[id]) {
                seen[id] = true;
                list.push({ browseId: id, title: title });
            }
        });
    });
    return list;
}

/** 1.x's playlists and channels in its sidebar not taken yet ([] none, or taken before): taken now, once */
export function takeOldPins(): RailPin[] {
    var shell = android();
    if (!shell || !shell.oldSidebar || load<boolean>(PINS_KEY)) {
        return [];
    }
    var list = oldPinsOf(shell.oldSidebar());
    save(PINS_KEY, true);
    return list;
}
