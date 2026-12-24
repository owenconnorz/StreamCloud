// The web app in a full-screen web view for Android TV and Google TV. The
// page is loaded from the APK's assets with access to every address, as webOS
// runs a packaged app. The page talks to the device through
// window.MeeTubeAndroid (src/core/platform.ts); the remote's keys, which the web
// view never sees, are handed to it as the LG remote's codes
// (src/core/keys.ts). An app with an entry on the home screen for each of its
// logos (a flavour's manifest) shows the one the page asks for, switched once
// the app is off the screen.

package io.yash.meetube.tv;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.Uri;
import android.os.Build;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class MainActivity extends Activity {
    /** startActivityForResult's code for Android's speech recognition */
    private static final int LISTEN = 1;
    /** requestPermissions' code for the microphone (the device's speech service, listening in the app) */
    private static final int MIC = 2;
    /** Both codes for Android's question on files (the settings' backup: files) */
    private static final int FILES = 3;
    /** Google TV's own voice input (else Android asks which app listens) */
    private static final String TV_VOICE = "com.google.android.katniss";
    /** The app's entries on the home screen, one for each logo, are named this and the logo's id (activity aliases
     * in a flavour's manifest; a flavour without them has the one entry of this activity) */
    private static final String LOGO = "io.yash.meetube.tv.logo.";
    private WebView web;
    /** What a card or a row's name on the home screen opened the app with, "watch <id> <seconds>" or "page <key>", or
     * another app, "link <address>", until the page takes it (HomeCards linkOf) */
    private volatile String homeLink;
    /** Between onResume and onPause: a question of Android's may be put to the viewer (HomeCards rows), and the
     * page asks for the home screen's rows itself as the app is left (HomeRefresh does not run) */
    static volatile boolean inFront;
    /** Android's keyboard asked for the web view's text field, and put away (the page's calls, run on the app's own
     * thread) */
    private final Runnable showKeyboard = () -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(web, 0);
    private final Runnable hideKeyboard = () -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(web.getWindowToken(), 0);
    /** The page's text field has Android's keyboard (asked for, not put away since: the page's calls) */
    private volatile boolean typing;
    /** The page's codes of the buttons the remote's codes do not name (lgCode): this plus Android's key code, or
     * SCAN_KEY plus the scan code of a button Android knows no key for (MeeTube TV's api/shortcuts.ts) */
    private static final int ANDROID_KEY = 100000;
    private static final int SCAN_KEY = 200000;
    /** The page asks for a shortcut's button (takeKeys): every button reaches it but the system's own (systemKey) */
    private volatile boolean asking;
    /** Of those buttons, the ones that reach the page the rest of the time (takeKeys: those with a shortcut), sorted */
    private volatile int[] passed = new int[0];
    /** The logo the page asked for on the home screen (null: none asked) */
    private volatile String wantedLogo;
    /** Speech recognition is up over the app (its voice screen, or the microphone's permission asked): the app is not
     * left */
    private boolean listening;
    /** When the voice screen was last opened (elapsedRealtime) */
    private long listenedAt;
    /** The device's speech service, listening in the app (listenHere; null: not made yet), whether it listens now, and
     * whether it got as far as listening this time (onReadyForSpeech) */
    private SpeechRecognizer recognizer;
    private boolean hearing;
    private boolean readied;
    /** A listening was cancelled (Back, the app left) and its service has said nothing since: an error before the next
     * one listens may be the cancelled one's late answer, or the next start refused as too close to the cancel */
    private boolean cancelled;
    /** A service that never gets as far as listening (no onReadyForSpeech, no error): cancelled after this long, the
     * page told it failed (the page's own silence is armed only once the service listens, so as not to cut off the
     * microphone's question) */
    private static final int READY_MS = 8000;
    private final Runnable neverReady = () -> {
        if (hearing && !readied) {
            Log.w("MeeTube", "voice search: the speech service did not listen within " + READY_MS + " ms");
            letGo();
            told("error", "no-ready");
        }
    };
    /** Whether this app's build listens in the app (its manifest has the microphone's permission; null: not looked) */
    private Boolean hearsHere;
    /** The viewer is leaving the app by their own doing (onUserLeaveHint), until it is back in front */
    private boolean leaving;
    /** The viewer's Picture in picture setting (the page says it), and whether the app is in the small window or going
     * into it (the page is not paused for it: the video plays on) */
    private boolean pipOnHome;
    private boolean pipping;
    /** The viewer's Background audio setting (the page says it): a playing video's sound goes on with the app off the
     * screen, the page and the player kept running (the page lets the player go itself where nothing plays) */
    private volatile boolean playOnHome;
    /** With the sound playing on off the screen (PlayOn runs): looked at every half minute, and the service ended at the
     * second look with nothing playing (the next video may be on its way at one) */
    private static final int LOOK_MS = 30000;
    private int silent;
    private final Runnable look = this::lookOn;
    /** The part only this app's build has (null: none) */
    private Extra extra;
    /** A YouTube link another app opened the app with, until the page has asked for it (Shell.link) */
    private volatile String link = "";
    /** The key of the page's second copy of what it keeps (copy, keep, kept), given to the page in its address (#):
     * the bridge is in every frame of the web view, YouTube's own and other sites' too, and those cannot read the
     * page's address */
    private final String copyKey = UUID.randomUUID().toString();
    /** The videos kept on the device, told to the page at each change (Downloads) */
    private final Downloads.Page downloads = list -> runOnUiThread(() -> {
        if (!isDestroyed()) {
            web.evaluateJavascript("window.meetubeDownloads&&meetubeDownloads(" + list + ")", null);
        }
    });

    /** A part only one app's build has (BuildConfig.EXTRA names its class): given the web view before the page loads,
     * told when the app is off the screen and when it goes */
    public interface Extra {
        void attach(WebView web);
        void stop();
        void destroy();
        /** A video plays on the whole screen (the small window may take it), and its shape (width, height) */
        boolean pipReady();
        /** A video is loaded and not paused */
        boolean playing();
        int[] pipShape();
        /** The small window is there or gone */
        void pip(boolean on);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Mode.legacy(this)) {
            Mode.forward(this, getIntent());
            return;
        }
        Mode.leave(this);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            // DevTools over adb
            WebView.setWebContentsDebuggingEnabled(true);
        }
        // (legacy mode's screens turn round for languages written from the right; the page does that by itself)
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        web = new WebView(this) {
            /** Back on Android's keyboard puts it away, which the page would not learn of until its next OK or
             * arrow (and MeeTube's own keyboard stays hidden meanwhile): told it at once, as other TVs' hosts do */
            @Override
            public boolean onKeyPreIme(int keyCode, KeyEvent e) {
                if (typing && keyCode == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                    evaluateJavascript("document.dispatchEvent(new CustomEvent('keyboardStateChange',{detail:{visibility:false}}))", null);
                }
                return super.onKeyPreIme(keyCode, e);
            }
        };
        opaque(web);
        WebSettings s = web.getSettings();
        asksAsApp(web);
        s.setMediaPlaybackRequiresUserGesture(false);
        // The page is laid out at 1280 wide (its viewport) and drawn at the
        // screen's size
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        // The page's text at the page's own sizes: Android's text size
        // (Accessibility) would enlarge it inside boxes measured for it
        s.setTextZoom(100);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                // Nothing until a stream's first picture (the web view's own
                // poster is a grey play icon; webOS draws none)
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                // Protected media for YouTube's own pages alone (a film in
                // its player, framed in MeeTube TV's page: asked of the
                // web view, which says no where nobody answers); all else
                // is refused
                Uri origin = request.getOrigin();
                String host = origin == null ? null : origin.getHost();
                boolean youtube = host != null && "https".equals(origin.getScheme())
                        && (host.equals("youtube.com") || host.endsWith(".youtube.com"));
                String media = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID;
                if (youtube && Arrays.asList(request.getResources()).contains(media)) {
                    request.grant(new String[] { media });
                } else {
                    request.deny();
                }
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // The page's process was ended (memory, on a small device):
                // the app starts afresh instead of going with it
                recreate();
                return true;
            }
        });
        web.addJavascriptInterface(new Shell(), "MeeTubeAndroid");
        setContentView(web);
        if (BuildConfig.EXTRA != null) {
            try {
                extra = (Extra) Class.forName(BuildConfig.EXTRA).getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                // (the build names its own class: one it has not is the build's fault, not to be run past)
                throw new IllegalStateException(e);
            }
            extra.attach(web);
        }
        // (not a card's link brought back with the task from the recent apps, or after Android ended the app: that
        // card was opened already)
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            homeLink = HomeCards.linkOf(getIntent());
        }
        link = linkOf(getIntent());
        web.loadUrl("file:///android_asset/index.html#" + copyKey);
    }

    /** Brought to the front again (one instance): by a card on the home screen, the page plays its video (HomeCards);
     * by a YouTube link, the page asks for it */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (Mode.legacy(this)) {
            Mode.forward(this, intent);
            return;
        }
        String card = HomeCards.linkOf(intent);
        if (card != null) {
            homeLink = card;
            web.evaluateJavascript("window.meetubeHomeLink&&meetubeHomeLink()", null);
            return;
        }
        String opened = linkOf(intent);
        if (!opened.isEmpty()) {
            link = opened;
            web.evaluateJavascript("window.meetubeLink&&meetubeLink()", null);
        }
    }

    /** What an intent asks the app to open: a YouTube address (opened as a link, or shared as text), else "". The page
     * reads it (main.ts linkTarget); nothing that is not a YouTube address goes to it */
    private static String linkOf(Intent intent) {
        if (intent == null) {
            return "";
        }
        String text = null;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            text = intent.getDataString();
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            text = intent.getStringExtra(Intent.EXTRA_TEXT);
        }
        if (text == null || !(text.contains("youtu") || text.startsWith("vnd.youtube"))) {
            return "";
        }
        return text.length() > 2000 ? "" : text;
    }

    @Override
    protected void onPause() {
        super.onPause();
        inFront = false;
        // (the microphone is let go with the app off the screen; the page is told it stopped)
        if (hearing) {
            letGo();
            told("end", "");
        }
        // The page hears visibilitychange (hidden) and stops what plays (not in the small window: the video plays on;
        // nor where its sound plays on)
        if (!pipping && !playsOn()) {
            web.onPause();
        } else if (!pipping) {
            keepOn();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        inFront = true;
        // (back from whatever was over the app, speech recognition too)
        listening = false;
        leaving = false;
        letOff();
        web.onResume();
        Downloads.open(this, downloads);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // (Home, or another app started from this one: the viewer's own doing)
        leaving = true;
        // A video on the whole screen goes on in a small window (not while the voice screen is being opened)
        if (pipOnHome && !listening) {
            enterPip();
        }
    }

    /** A video plays that Background audio keeps on with the app off the screen */
    private boolean playsOn() {
        return playOnHome && extra != null && extra.playing();
    }

    /** Android told that the app plays on off the screen, so that it lets it (PlayOn) */
    private void keepOn() {
        silent = 0;
        web.removeCallbacks(look);
        web.postDelayed(look, LOOK_MS);
        PlayOn.start(this);
    }

    private void letOff() {
        web.removeCallbacks(look);
        PlayOn.stop(this);
    }

    private void lookOn() {
        silent = playsOn() ? 0 : silent + 1;
        if (silent > 1) {
            letOff();
        } else {
            web.postDelayed(look, LOOK_MS);
        }
    }

    /** The video goes on in a small window over what the viewer goes to (Android 8.0 and up, where the device has one) */
    private void enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || extra == null || pipping || !extra.pipReady()) {
            return;
        }
        pipping = intoPip(extra.pipShape());
    }

    @TargetApi(Build.VERSION_CODES.O)
    private boolean intoPip(int[] shape) {
        // (Android takes shapes from 1:2.39 to 2.39:1)
        float ratio = Math.max(1 / 2.39f, Math.min(2.39f, shape[0] / (float) shape[1]));
        try {
            return enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(Math.round(ratio * 1000), 1000)).build());
        } catch (IllegalStateException | IllegalArgumentException e) {
            Log.w("MeeTube", "picture in picture: " + e);
            return false;
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean in, Configuration config) {
        super.onPictureInPictureModeChanged(in, config);
        pipping = in;
        if (extra != null) {
            extra.pip(in);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Off the screen because the viewer left it (Home, out of the app, another app): the home screen's entry is
        // switched now. Switched while the app shows, Android would end the task started from the entry that goes
        // off, and close the app; so neither under the screen saver or in standby, where the app is still the one in
        // front and would be gone at the wake-up. The page asks for its logo at every start, so a switch not made now
        // is made when the viewer next leaves
        if (!listening && (leaving || isFinishing())) {
            showHomeLogo();
        }
        // (the small window was closed: the page stops what plays, as it does when the app is off the screen; not a
        // video whose sound plays on)
        pipping = false;
        boolean on = playsOn();
        if (on) {
            keepOn();
        } else {
            web.onPause();
        }
        // (the home screen's rows of the app's are asked for anew by a job from here on, where it has any: HomeRefresh)
        HomeCards.jobAsRows(this);
        if (extra != null && !on) {
            extra.stop();
        }
    }

    @Override
    protected void onDestroy() {
        if (web == null) {
            // (legacy mode is on: nothing was made)
            super.onDestroy();
            Mode.end();
            return;
        }
        letOff();
        Downloads.close(downloads);
        if (extra != null) {
            extra.destroy();
        }
        if (recognizer != null) {
            recognizer.destroy();
        }
        // A web view is destroyed out of its window (also after recreate())
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
        if (Mode.legacy(this)) {
            Mode.end();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == FILES) {
            listening = false;
            // (allowed or not: what the app may see now)
            filesNow(null, "none");
            return;
        }
        if (request != LISTEN) {
            return;
        }
        listening = false;
        // (the voice screen closed without words, Back on it: the page is told it stopped. Closed at once, before
        // anyone could press Back: a box whose voice screen is an empty shell, the page told it failed; issue #23)
        if (result != RESULT_OK || data == null) {
            boolean atOnce = SystemClock.elapsedRealtime() - listenedAt < 1000;
            told(atOnce ? "error" : "end", atOnce ? "the voice screen closed at once" : "");
            return;
        }
        heard(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS));
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == FILES) {
            listening = false;
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                filesNow(toSave, "none");
            } else {
                backedUp("denied", "");
            }
            toSave = null;
            return;
        }
        if (request != MIC) {
            return;
        }
        listening = false;
        // Refused (or not declared by this app's build; "don't ask again" too, answered at once with no question): the
        // device's voice screen over the app, which listens by its own permission, the page told why (it fails on an
        // NVIDIA Shield, issue #24: the viewer is to know the microphone is the cause). The question broken off (no
        // answer): nothing, the page told it stopped
        if (results.length == 0) {
            told("end", "");
        } else if (results[0] == PackageManager.PERMISSION_GRANTED) {
            hearHere();
        } else {
            told("denied", "");
            listenOver(voiceScreen());
        }
    }

    /** The settings to save, kept while Android asks for the files (null: the newest backup is looked for) */
    private String toSave;

    /** The settings' backup (Backup): text written, or (null) the newest one read; Android asked first up to its 10 */
    private void files(String text) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            toSave = text;
            // (Android's question over the app: not left)
            listening = true;
            requestPermissions(new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE }, FILES);
        } else {
            filesNow(text, Backup.hidden() ? "hidden" : "none");
        }
    }

    /** As files, with what Android lets the app see; none: what the page is told where there is no backup */
    private void filesNow(String text, String none) {
        new Thread(() -> {
            try {
                if (text != null) {
                    backedUp("saved", Backup.save(text));
                    return;
                }
                File newest = Backup.newest();
                backedUp(newest != null ? "found" : none, newest != null ? Backup.read(newest) : "");
            } catch (IOException | RuntimeException e) {
                Log.w("MeeTube", "settings' backup: " + e);
                backedUp("failed", String.valueOf(e.getMessage()));
            }
        }, "backup").start();
    }

    /** How the backup went, to the page (src/youtube/api/backup.ts) */
    private void backedUp(String state, String text) {
        runOnUiThread(() -> web.evaluateJavascript(
                "window.meetubeBackup&&meetubeBackup(" + JSONObject.quote(state) + "," + JSONObject.quote(text) + ")", null));
    }

    /** What was said, to the page (window.meetubeHeard: the first of the recognizer's guesses); nothing heard: the page
     * told so (window.meetubeListening) */
    private void heard(ArrayList<String> said) {
        if (said != null && !said.isEmpty() && !said.get(0).isEmpty()) {
            web.evaluateJavascript("window.meetubeHeard&&meetubeHeard(" + JSONObject.quote(said.get(0)) + ")", null);
        } else {
            told("nothing", "");
        }
    }

    /** How the listening in the app goes, to the page (window.meetubeListening: 'ready' listening now, 'speech' speech
     * begun or ended (words may still come without 'partial'), 'partial' the words so far, 'over' the voice screen over
     * the app instead, 'denied' the same for the app's microphone refused, 'nothing' nothing heard, 'error' and the
     * service's code, 'end' stopped) */
    private void told(String state, String text) {
        web.evaluateJavascript("window.meetubeListening&&meetubeListening(" + JSONObject.quote(state) + "," + JSONObject.quote(text) + ")", null);
    }

    /** The device's voice screen (Google TV's own where there are several), to start over the app; null: none */
    private Intent voiceScreen() {
        Intent intent = speech();
        List<ResolveInfo> listeners = getPackageManager().queryIntentActivities(intent, 0);
        if (listeners.isEmpty()) {
            return null;
        }
        ResolveInfo chosen = listeners.get(0);
        for (ResolveInfo r : listeners) {
            if (TV_VOICE.equals(r.activityInfo.packageName)) {
                chosen = r;
            }
        }
        return intent.setComponent(new ComponentName(chosen.activityInfo.packageName, chosen.activityInfo.name));
    }

    /** The device's voice screen over the app (screen: voiceScreen's; null: none, the page told so) */
    private void listenOver(Intent screen) {
        if (screen == null) {
            told("error", "no voice input");
            return;
        }
        listening = true;
        listenedAt = SystemClock.elapsedRealtime();
        startActivityForResult(screen, LISTEN);
    }

    /** Whether the device's speech service listens for this app in the app: there is one, and this app's build has the
     * microphone's permission in its manifest (MeeTube TV's; the others keep the voice screen) */
    private boolean hearsHere() {
        if (hearsHere == null) {
            boolean declared = false;
            try {
                String[] asked = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
                declared = asked != null && Arrays.asList(asked).contains(Manifest.permission.RECORD_AUDIO);
            } catch (PackageManager.NameNotFoundException e) {
                declared = false;
            }
            hearsHere = declared;
        }
        return hearsHere && SpeechRecognizer.isRecognitionAvailable(this);
    }

    /** The device's speech service, listening in the app with its microphone (the remote's turns on by itself): the
     * words as they come and what was said to the page. On an NVIDIA Shield (Android 11) Google TV's voice screen
     * fails whichever app starts it, even from ADB, its own service refusing it ("without RECORD_AUDIO permissions",
     * issue #24, 2026-12-07); the service called by the app itself listens, with the app's own microphone
     * permission. A refusal of that permission by the service, or a failure before it listened that is not the
     * network's: the voice screen over the app (it may still work where the service does not) */
    private void hearHere() {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    // (a late one of a listening cancelled, by Back or the app left: no "Listening..." again without a microphone, the retry after a cancel kept)
                    if (!hearing) {
                        return;
                    }
                    readied = true;
                    cancelled = false;
                    web.removeCallbacks(neverReady);
                    told("ready", "");
                }

                @Override
                public void onPartialResults(Bundle partial) {
                    // (a late one of a listening cancelled, by Back or the app left: nothing to the page)
                    if (!hearing) {
                        return;
                    }
                    ArrayList<String> said = partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (said != null && !said.isEmpty() && !said.get(0).isEmpty()) {
                        told("partial", said.get(0));
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    // (a late answer of a listening cancelled, by Back or the app left: nothing searched behind
                    // another screen; SpeechRecognizer's cancel does not drop what it already posted)
                    if (!hearing) {
                        cancelled = false;
                        return;
                    }
                    hearing = false;
                    cancelled = false;
                    web.removeCallbacks(neverReady);
                    heard(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                }

                @Override
                public void onError(int error) {
                    // (a late one of a listening cancelled, by Back or the app left: no voice screen behind it)
                    if (!hearing) {
                        cancelled = false;
                        return;
                    }
                    // (an error before listening, after a cancel: the cancelled one's late answer, or this start
                    // refused as too close to it, commonly busy (8) or client (5); started once more, not mistaken for
                    // a weak service)
                    if (cancelled && !readied) {
                        cancelled = false;
                        Log.i("MeeTube", "voice search: error " + error + " after a cancel, started once more");
                        recognizer.cancel();
                        start();
                        return;
                    }
                    hearing = false;
                    web.removeCallbacks(neverReady);
                    Intent screen;
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        // (the page told the microphone is the cause only where it is this app's that is refused: a
                        // service short of its own, as Google TV's on the Shield, is not the viewer's to allow)
                        told(micGranted() ? "over" : "denied", "");
                        listenOver(voiceScreen());
                    } else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        told("nothing", "");
                    } else if (!readied && !offline(error) && error != SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                            && (screen = voiceScreen()) != null) {
                        // (a service that never got as far as listening, a weak one of a box or one without the
                        // language: the device's voice screen may still work, as it did before the app listened; its
                        // code to the page's log. Busy is a collision of two listenings, not a weak service)
                        Log.w("MeeTube", "voice search: the speech service failed before it listened (" + error + "), the voice screen instead");
                        told("over", String.valueOf(error));
                        listenOver(screen);
                    } else {
                        told("error", String.valueOf(error));
                    }
                }

                @Override
                public void onBeginningOfSpeech() {
                    // (a late one of a listening cancelled, by Back or the app left: nothing to the page)
                    if (!hearing) {
                        return;
                    }
                    cancelled = false;
                    // (the page's own end waits longer once speech is heard: a service may send no partial words)
                    told("speech", "");
                }

                @Override
                public void onRmsChanged(float rms) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    // (a late one of a listening cancelled, by Back or the app left: nothing to the page)
                    if (!hearing) {
                        return;
                    }
                    told("speech", "");
                }

                @Override
                public void onEvent(int type, Bundle params) {
                }
            });
        }
        // (no cancel first: nothing listens here, listenHere asks nothing while it does and stopListening cancelled)
        hearing = true;
        start();
    }

    /** The service asked to listen, and its own end where it never does (neverReady) */
    private void start() {
        readied = false;
        web.removeCallbacks(neverReady);
        web.postDelayed(neverReady, READY_MS);
        recognizer.startListening(speech()
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName()));
    }

    /** The listening in the app cancelled (Back, the app left, the service that never listened): a late error of it
     * not taken for the next one's */
    private void letGo() {
        hearing = false;
        cancelled = true;
        web.removeCallbacks(neverReady);
        recognizer.cancel();
    }

    /** A speech service's failure of the network or its server (SpeechRecognizer's codes; 10 too many requests and 11
     * server disconnected on API 31+, by value): the device's voice screen behind the same, no help */
    private static boolean offline(int error) {
        return error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || error == SpeechRecognizer.ERROR_NETWORK
                || error == SpeechRecognizer.ERROR_SERVER || error == 10 || error == 11;
    }

    /** Whether this app has the microphone's permission (granted at install before Android 6) */
    private boolean micGranted() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        // A keyboard's Enter while the page's text field has Android's
        // keyboard: the field's own, a key typed there (the page hands the
        // text over by it), where the remote's OK stays the app's (the
        // field left, it brings Android's keyboard back)
        if (typing && (key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            return super.dispatchKeyEvent(e);
        }
        int code = lgCode(key);
        if (code == 0) {
            // Home, volume, the Assistant: the system's. Another button the page's while it asks for a shortcut's (but
            // the system's own), or where it has one: its press alone, its release kept from the system too; none
            // while the page's text field has Android's keyboard (its keys the field's)
            int other = typing ? 0 : otherCode(e);
            if (other == 0 || (asking ? systemKey(key) : Arrays.binarySearch(passed, other) < 0)) {
                return super.dispatchKeyEvent(e);
            }
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                web.evaluateJavascript("window.meetubeKey&&meetubeKey(" + other + ",false," + (e.getRepeatCount() == 0) + ")", null);
            }
            return true;
        }
        // Down, with whether it is a press and not a held key's repeat
        // (Android counts those); up only for OK, as holding OK is a key
        // of its own (the page has no use for the others)
        boolean up = e.getAction() == KeyEvent.ACTION_UP;
        if (!up || code == 13) {
            web.evaluateJavascript("window.meetubeKey&&meetubeKey(" + code + "," + up + "," + (e.getRepeatCount() == 0) + ")", null);
        }
        return true;
    }

    /** Android's speech recognition, in the app's language (BuildConfig; empty: the device's) */
    private static Intent speech() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, BuildConfig.SPEECH_PROMPT);
        if (!BuildConfig.SPEECH_LANGUAGE.isEmpty()) {
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, BuildConfig.SPEECH_LANGUAGE);
        }
        return intent;
    }

    /** The app's entries on the home screen that stand for a logo (none in a flavour without them) */
    private List<ActivityInfo> logoEntries() {
        List<ActivityInfo> entries = new ArrayList<>();
        try {
            ActivityInfo[] all = getPackageManager().getPackageInfo(getPackageName(),
                    PackageManager.GET_ACTIVITIES | PackageManager.MATCH_DISABLED_COMPONENTS).activities;
            if (all != null) {
                for (ActivityInfo a : all) {
                    if (a.name.startsWith(LOGO)) {
                        entries.add(a);
                    }
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
            // (the app's own package: always there)
        }
        return entries;
    }

    /** Whether an entry is on: as it was switched, else as the manifest has it */
    private boolean isOn(ActivityInfo entry) {
        int state = getPackageManager().getComponentEnabledSetting(new ComponentName(this, entry.name));
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && entry.enabled;
    }

    /** Shows the logo the page asked for on the home screen: its entry on, then the others off (so there is never
     * none); nothing where it is on already, or there is no entry of it. The app keeps running. */
    private void showHomeLogo() {
        String wanted = wantedLogo;
        if (wanted == null) {
            return;
        }
        wantedLogo = null;
        List<ActivityInfo> entries = logoEntries();
        ActivityInfo chosen = null;
        for (ActivityInfo a : entries) {
            if (a.name.equals(LOGO + wanted)) {
                chosen = a;
            }
        }
        if (chosen == null) {
            return;
        }
        PackageManager pm = getPackageManager();
        if (!isOn(chosen)) {
            pm.setComponentEnabledSetting(new ComponentName(this, chosen.name), PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
        }
        for (ActivityInfo a : entries) {
            if (a != chosen && isOn(a)) {
                pm.setComponentEnabledSetting(new ComponentName(this, a.name), PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);
            }
        }
    }

    /** The display's mode at its current resolution with this refresh rate, 0: none */
    @TargetApi(Build.VERSION_CODES.M)
    private static int modeAt(Display display, float hz) {
        Display.Mode now = display.getMode();
        for (Display.Mode m : display.getSupportedModes()) {
            if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()
                    && Math.abs(m.getRefreshRate() - hz) < 0.1f) {
                return m.getModeId();
            }
        }
        return 0;
    }

    /** The window's wish for a display mode (0: none): it holds while it shows, the TV goes back to its own rate after */
    @TargetApi(Build.VERSION_CODES.M)
    private void preferMode(int mode) {
        runOnUiThread(() -> {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (lp.preferredDisplayModeId != mode) {
                lp.preferredDisplayModeId = mode;
                getWindow().setAttributes(lp);
            }
        });
    }

    /** The LG remote's code for an Android key (src/core/keys.ts), 0: not the app's */
    private static int lgCode(int key) {
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            return 48 + key - KeyEvent.KEYCODE_0;
        }
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return 37;
            case KeyEvent.KEYCODE_DPAD_UP: return 38;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return 39;
            case KeyEvent.KEYCODE_DPAD_DOWN: return 40;
            // (a gamepad's A and B, as a PlayStation pad's Cross and Circle: OK and Back here, Android's own fallback
            // to them never comes, the web view taking the button itself; issue #17)
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: return 13;
            // Esc: Back on the PC's keyboard in the emulator
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE: return 461;
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_PAGE_UP: return 33;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN: return 34;
            case KeyEvent.KEYCODE_PROG_RED: return 403;
            case KeyEvent.KEYCODE_PROG_GREEN: return 404;
            case KeyEvent.KEYCODE_PROG_YELLOW: return 405;
            case KeyEvent.KEYCODE_PROG_BLUE: return 406;
            case KeyEvent.KEYCODE_GUIDE: return 458;
            // The media keys as LG's remote sends them; play/pause in one key as the browsers' code (MeeTube Twitch
            // knew it from the web view before)
            case KeyEvent.KEYCODE_MEDIA_PLAY: return 415;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: return 19;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return 179;
            case KeyEvent.KEYCODE_MEDIA_REWIND: return 412;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return 417;
            case KeyEvent.KEYCODE_MEDIA_STOP: return 413;
            case KeyEvent.KEYCODE_INFO: return 457;
            // A search key (the Assistant key never comes: the system keeps it)
            case KeyEvent.KEYCODE_SEARCH:
            // (a remote's voice key, where the device's system leaves it to the app: a box without Google's Assistant,
            // issue #23)
            case KeyEvent.KEYCODE_VOICE_ASSIST: return 10084;
            default: return 0;
        }
    }

    /** The page's code of a button the remote's codes do not name (lgCode): ANDROID_KEY plus its key code, or SCAN_KEY
     * plus its scan code where Android knows no key for it; 0: none, for a button the web view gives a code of its own
     * (webKnows: it reaches the page by that, as it always did, a shortcut on it kept) or one Android makes another
     * key of where the app leaves it (fallsBack: a gamepad's A is OK, its B Back) */
    private static int otherCode(KeyEvent e) {
        int key = e.getKeyCode();
        if (key == KeyEvent.KEYCODE_UNKNOWN) {
            int scan = e.getScanCode();
            return scan > 0 ? SCAN_KEY + scan : 0;
        }
        return webKnows(key) || fallsBack(key) ? 0 : ANDROID_KEY + key;
    }

    /** A gamepad's buttons Android makes another key of where the app leaves them (its Generic.kcm: A, C, Z, Start,
     * the sticks, the numbered ones OK; B Back; X Del; Y Space; Select Menu; Mode Home; KeyCharacterMap's
     * getFallbackAction, which would tell, is hidden from apps): all but the shoulder buttons */
    private static boolean fallsBack(int key) {
        return KeyEvent.isGamepadButton(key) && !(key >= KeyEvent.KEYCODE_BUTTON_L1 && key <= KeyEvent.KEYCODE_BUTTON_R2);
    }

    /** The buttons the web view gives the page a key code of its own (Chromium's KeyboardCodeFromAndroidKeyCode, those
     * lgCode leaves): the letters, the punctuation, Space, Del, Tab, the modifiers, F1 to F12, the number pad, Home and
     * End, the media keys' Next and Previous, Bookmark, Forward, Refresh. Not Menu: the web view gives it no page
     * (Chromium's shouldPropagateKey, as Home, Back, the call keys, the camera's, the volume keys; seen on Android 16) */
    private static boolean webKnows(int key) {
        switch (key) {
            // (Chromium's table has none for these, amid those it has: some are the system's, systemKey)
            case KeyEvent.KEYCODE_SYM:
            case KeyEvent.KEYCODE_EXPLORER:
            case KeyEvent.KEYCODE_ENVELOPE:
            case KeyEvent.KEYCODE_AT:
            case KeyEvent.KEYCODE_NUM:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_FOCUS:
            case KeyEvent.KEYCODE_FUNCTION:
            case KeyEvent.KEYCODE_SYSRQ:
            case KeyEvent.KEYCODE_MEDIA_CLOSE:
            case KeyEvent.KEYCODE_MEDIA_EJECT:
            case KeyEvent.KEYCODE_MEDIA_RECORD:
                return false;
            case KeyEvent.KEYCODE_CLEAR:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_BOOKMARK:
            case KeyEvent.KEYCODE_REFRESH:
                return true;
            default:
                return key >= KeyEvent.KEYCODE_A && key <= KeyEvent.KEYCODE_PLUS
                        || key >= KeyEvent.KEYCODE_FORWARD_DEL && key <= KeyEvent.KEYCODE_NUMPAD_DOT;
        }
    }

    /** The system's own buttons, never a shortcut: Home and power, the volume and mute, the Assistant and voice, the
     * inputs, sources and tuners, Settings, notifications, the app switcher, the apps' own buttons, the profiles, the
     * brightness, a remote's pairing, the phone's call keys and camera, the screenshot, the language */
    private static boolean systemKey(int key) {
        if (key >= KeyEvent.KEYCODE_TV_TERRESTRIAL_ANALOG && key <= KeyEvent.KEYCODE_TV_INPUT_VGA_1
                || key >= KeyEvent.KEYCODE_SYSTEM_NAVIGATION_UP && key <= KeyEvent.KEYCODE_SYSTEM_NAVIGATION_RIGHT
                || key >= KeyEvent.KEYCODE_CONTACTS && key <= KeyEvent.KEYCODE_CALCULATOR
                || key >= KeyEvent.KEYCODE_VIDEO_APP_1 && key <= KeyEvent.KEYCODE_DEMO_APP_4) {
            return true;
        }
        switch (key) {
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_TV_POWER:
            case KeyEvent.KEYCODE_STB_POWER:
            case KeyEvent.KEYCODE_AVR_POWER:
            case KeyEvent.KEYCODE_SLEEP:
            case KeyEvent.KEYCODE_SOFT_SLEEP:
            case KeyEvent.KEYCODE_WAKEUP:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE:
            case KeyEvent.KEYCODE_ASSIST:
            case KeyEvent.KEYCODE_VOICE_ASSIST:
            case KeyEvent.KEYCODE_TV_INPUT:
            case KeyEvent.KEYCODE_STB_INPUT:
            case KeyEvent.KEYCODE_AVR_INPUT:
            case KeyEvent.KEYCODE_SETTINGS:
            case KeyEvent.KEYCODE_NOTIFICATION:
            case KeyEvent.KEYCODE_APP_SWITCH:
            case KeyEvent.KEYCODE_ALL_APPS:
            case KeyEvent.KEYCODE_BRIGHTNESS_UP:
            case KeyEvent.KEYCODE_BRIGHTNESS_DOWN:
            case KeyEvent.KEYCODE_PAIRING:
            case KeyEvent.KEYCODE_PROFILE_SWITCH:
            case KeyEvent.KEYCODE_LANGUAGE_SWITCH:
            case KeyEvent.KEYCODE_CALL:
            case KeyEvent.KEYCODE_ENDCALL:
            case KeyEvent.KEYCODE_CAMERA:
            case KeyEvent.KEYCODE_FOCUS:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_SYSRQ:
            case KeyEvent.KEYCODE_EXPLORER:
            case KeyEvent.KEYCODE_ENVELOPE:
                return true;
            default:
                return false;
        }
    }

    /** A decoder in hardware: Android 10 says so; before, Android's own software decoders are known by name */
    private static boolean inHardware(MediaCodecInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated();
        }
        String name = info.getName().toLowerCase();
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.contains(".sw.");
    }

    /** The TV's screen */
    private Display screen() {
        return ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
    }

    /** The web view opaque again, in the page's own colour (read as a
     * value: the calls that name a colour are out of use, or newer than
     * Android 5.1) */
    public static void opaque(WebView web) {
        TypedValue page = new TypedValue();
        web.getResources().getValue(R.color.background, page, true);
        web.setBackgroundColor(page.data);
    }

    /** What a page of the app's needs to ask other sites as the app does (the activity's page, and the page with no
     * screen that asks for the home screen's rows: HomeRefresh): its scripts and storage, the user agent the build
     * names, the page a file that asks other sites, and their cookies in its frames */
    static void asksAsApp(WebView web) {
        WebSettings s = web.getSettings();
        if (BuildConfig.USER_AGENT != null) {
            s.setUserAgentString(BuildConfig.USER_AGENT);
        }
        // Frames of other sites keep their cookies (a framed site stays signed in)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        otherSitesFromFile(s);
    }

    /** The page is a file of the app's own and asks other sites (the
     * broadcaster's, YouTube's): allowed by a switch Android marks as
     * out of use, with nothing in its place short of serving the page
     * from an address */
    @SuppressWarnings("deprecation")
    private static void otherSitesFromFile(WebSettings s) {
        s.setAllowUniversalAccessFromFileURLs(true);
    }

    /** The screen's lines on Android 5.1, which names no modes: by the
     * call Android marks as out of use (the size the app is drawn at
     * lacks a navigation bar's lines where a device has one) */
    @SuppressWarnings("deprecation")
    private static int realLines(Display display) {
        Point size = new Point();
        display.getRealSize(size);
        return Math.min(size.x, size.y);
    }

    /** A decoder's word on a picture's size at a frame rate (0: any), asked as Android's own player (Media3) asks it:
     * the size rounded up to the decoder's alignment (a 3840x1608 ultrawide picture is not refused for its odd lines),
     * the frame rate floored (YouTube's 60 may be 59.94, a hair over a limit), and from Android 10 the performance
     * points where it names any (what it plays: they decide, its size and rate limits otherwise). A no for a size the
     * decoder takes at some rate is not the last word: the page tries that rate as a video plays it (api/streams.ts
     * rateDoubt), so points or limits that undersell a decoder cost one trial, and ones that oversell it are caught.
     * lenient (HDR, which the page does not try): either the points or the limits saying yes is a yes, as HDR was
     * asked before the points were (a decoder whose points name 4K at 30 alone keeps its HDR at 60) */
    private static boolean sized(MediaCodecInfo.VideoCapabilities caps, int width, int height, double fps, boolean lenient) {
        int w = aligned(width, caps.getWidthAlignment());
        int h = aligned(height, caps.getHeightAlignment());
        if (fps < 1) {
            return caps.isSizeSupported(w, h);
        }
        double rate = Math.floor(fps);
        Boolean points = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? covered(caps, w, h, (int) rate) : null;
        if (points != null && (points || !lenient)) {
            return points;
        }
        return caps.areSizeAndRateSupported(w, h, rate);
    }

    /** n rounded up to a multiple of by */
    private static int aligned(int n, int by) {
        return by > 1 ? (n + by - 1) / by * by : n;
    }

    /** Whether one of a decoder's performance points covers this size at this frame rate (null: it names none) */
    @TargetApi(Build.VERSION_CODES.Q)
    private static Boolean covered(MediaCodecInfo.VideoCapabilities caps, int width, int height, int fps) {
        List<MediaCodecInfo.VideoCapabilities.PerformancePoint> points = caps.getSupportedPerformancePoints();
        if (points == null || points.isEmpty()) {
            return null;
        }
        MediaCodecInfo.VideoCapabilities.PerformancePoint wanted = new MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, fps);
        for (MediaCodecInfo.VideoCapabilities.PerformancePoint point : points) {
            if (point.covers(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** The video types the page asks about, as Android names them (videoType) */
    private static final String[] VIDEO_TYPES = { "video/avc", "video/x-vnd.on2.vp9", "video/av01" };

    /** A decoder of one of those types: whether it is in hardware, and what it takes */
    private static final class Decoder {
        final String type;
        final boolean hardware;
        final MediaCodecInfo.CodecCapabilities caps;

        Decoder(String type, boolean hardware, MediaCodecInfo.CodecCapabilities caps) {
            this.type = type;
            this.hardware = hardware;
            this.caps = caps;
        }
    }

    /** The device's video decoders, read once (the list does not change while the app runs; reading it makes an
     * object for every codec the device has, and asking one what it takes a copy of that: at every call of decodes
     * before) */
    private static volatile Decoder[] decoders;

    private static Decoder[] decoders() {
        Decoder[] list = decoders;
        if (list == null) {
            List<Decoder> found = new ArrayList<>();
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder()) {
                    continue;
                }
                for (String type : info.getSupportedTypes()) {
                    for (String asked : VIDEO_TYPES) {
                        if (type.equalsIgnoreCase(asked)) {
                            found.add(new Decoder(asked, inHardware(info), info.getCapabilitiesForType(type)));
                        }
                    }
                }
            }
            list = decoders = found.toArray(new Decoder[0]);
        }
        return list;
    }

    /** The most lines (a picture's short side) a software decoder is trusted with: past it, hardware only (decodes) */
    private static final int SOFTWARE_LINES = 1080;

    /** Whether a decoder of this type (videoType), in hardware alone where hardware says so, takes a picture of this
     * size at this frame rate (0: any) and names each of profiles (none: whatever it names); lenient: as sized */
    private static boolean decoder(String type, boolean hardware, int[] profiles, int width, int height, double fps, boolean lenient) {
        for (Decoder d : decoders()) {
            if (!d.type.equals(type) || hardware && !d.hardware || !takes(d.caps.getVideoCapabilities(), width, height, fps, lenient)) {
                continue;
            }
            boolean all = true;
            for (int i = 0; all && i < profiles.length; i++) {
                all = names(d.caps, profiles[i]);
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    /** Android's type of a page's video codec (an MSE codec: avc1, vp9, vp09, av01) */
    private static String videoType(String codec) {
        return codec.startsWith("av01") ? "video/av01" : codec.startsWith("vp9") || codec.startsWith("vp09") ? "video/x-vnd.on2.vp9"
                : "video/avc";
    }

    /** Whether a decoder's video capabilities take a picture of this size at this frame rate (0: any); an upright
     * picture also as the same one lying: decoders name their sizes lying, 1920x1088 at most on many, and play
     * 1080x1920 all the same; Android's own player asks them so too. Not before Android 9: a TCL with Android 8.0
     * restarted whole a few seconds into Shorts (issue #30), and a decoder of that age that does not name the upright
     * size is taken at its word (a smaller copy plays) */
    private static boolean takes(MediaCodecInfo.VideoCapabilities caps, int width, int height, double fps, boolean lenient) {
        return caps != null && (sized(caps, width, height, fps, lenient) || height > width
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && sized(caps, height, width, fps, lenient));
    }

    /** The profiles a decoder must name to play YouTube's HDR in this codec and range (eotf: smpte2084, PQ, HDR10;
     * arib-std-b67, HLG), each of them: VP9's 10-bit profile 2, and for PQ its HDR one too (Android asks a decoder
     * that plays HDR10 in VP9 to name both); AV1's 10-bit HDR10 profile for either range (Media3 asks for it where
     * the format's colours are HDR's: io.yash.meetube.tv.Sent). None: no HDR in the codec, or before the API that
     * names the profile */
    private static int[] hdrProfiles(String type, String eotf) {
        boolean pq = "smpte2084".equals(eotf);
        if (!pq && !"arib-std-b67".equals(eotf) || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return null;
        }
        if (type.equals("video/x-vnd.on2.vp9")) {
            return pq ? new int[] { MediaCodecInfo.CodecProfileLevel.VP9Profile2, MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR }
                    : new int[] { MediaCodecInfo.CodecProfileLevel.VP9Profile2 };
        }
        if (type.equals("video/av01") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new int[] { MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 };
        }
        return null;
    }

    /** Whether a decoder names this profile at any level */
    private static boolean names(MediaCodecInfo.CodecCapabilities caps, int profile) {
        for (MediaCodecInfo.CodecProfileLevel pl : caps.profileLevels) {
            if (pl.profile == profile) {
                return true;
            }
        }
        return false;
    }

    /** The HDR types the screen shows in its mode now (Display.HdrCapabilities' HDR_TYPE_*): the mode's own list
     * from Android 14 (the screen's list is out of use there), with the screen's list besides, which a device may
     * still fill where the mode's is empty; before Android 7.0 none */
    @SuppressWarnings("deprecation")
    private static int[] screenHdrTypes(Display display) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return new int[0];
        }
        Display.HdrCapabilities caps = display.getHdrCapabilities();
        int[] all = caps == null ? new int[0] : caps.getSupportedHdrTypes();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            int[] mode = display.getMode().getSupportedHdrTypes();
            int[] both = Arrays.copyOf(mode, mode.length + all.length);
            System.arraycopy(all, 0, both, mode.length, all.length);
            all = both;
        }
        return all;
    }

    /** The page's second copy (keep, kept): a power cut cannot break it, where the web view's own storage can lose
     * what was written after a write the cut broke (Android keeps the file before as a backup while it writes it anew
     * and syncs it to the disk, and goes back to the backup if a write did not end) */
    private static SharedPreferences copy(Context c) {
        return c.getSharedPreferences("page-copy", MODE_PRIVATE);
    }

    /** What each page of the app's has of the shell, the one with no screen too (HomeRefresh): Android's version, the
     * home screen's cards, and the page's second copy by the key the shell gave that page (copyKey: in its address) */
    static class PageShell {
        private final Context c;
        private final String copyKey;

        PageShell(Context c, String copyKey) {
            this.c = c;
            this.copyKey = copyKey;
        }

        /** Android's release version alone ("14"), as the version check names it */
        @JavascriptInterface
        public String osVersion() {
            return Build.VERSION.RELEASE;
        }

        /** MeeTube's cards on the home screen made these (JSON, src/youtube/api/home-cards.ts), on the cards' own thread
         * (HomeCards) */
        @JavascriptInterface
        public void homeCards(String cards) {
            if (cards != null) {
                HomeCards.show(c, cards);
            }
        }

        /** A key the page keeps, as it is now stored there (null: removed), into its second copy (src/youtube/core/
         * store.ts), for the page that has the copy's key alone and for the page's own keys: written in the
         * background, at once */
        @JavascriptInterface
        public void keep(String key, String value, String token) {
            if (copyKey.equals(token) && key != null && key.startsWith("meetube.")) {
                copy(c).edit().putString(key, value).apply();
            }
        }

        /** The page's second copy, as JSON (each key with its value), for the page that has its key alone */
        @JavascriptInterface
        public String kept(String token) {
            return copyKey.equals(token) ? new JSONObject(copy(c).getAll()).toString() : "{}";
        }
    }

    /** The page's calls (src/core/platform.ts: AndroidShell); they come on a thread of their own */
    private class Shell extends PageShell {
        Shell() {
            super(MainActivity.this, copyKey);
        }

        /** The device's own kind of processor ("arm64-v8a", "armeabi-v7a"), for the APK that suits it */
        @JavascriptInterface
        public String abi() {
            return Build.SUPPORTED_ABIS[0];
        }

        /** What MeeTube TV 1.x kept of its sidebar in this app's files, every profile's (app_prefs/<profile>_sidebar_data),
         * joined by %FILE% ('' none); read only: api/oldapp.ts brings its playlists and channels over once */
        @JavascriptInterface
        public String oldSidebar() {
            File[] files = new File(getFilesDir(), "app_prefs").listFiles();
            StringBuilder all = new StringBuilder();
            for (File file : files != null ? files : new File[0]) {
                if (file.isFile() && file.getName().endsWith("sidebar_data") && file.length() < 200000) {
                    all.append(all.length() > 0 ? "%FILE%" : "").append(fileText(file));
                }
            }
            return all.toString();
        }

        private String fileText(File file) {
            try (InputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                }
                return out.toString("UTF-8");
            } catch (Exception e) {
                return "";
            }
        }

        /** What MeeTube TV 1.x kept of its signed-in accounts in this app's files ('' none: a new install, or nothing
         * there); read only: api/oldapp.ts takes the sign-in from it once */
        @JavascriptInterface
        public String oldAccounts() {
            File file = new File(getFilesDir(), "global_prefs/media_service_account_data");
            if (!file.isFile() || file.length() > 200000) {
                return "";
            }
            try (InputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                }
                return out.toString("UTF-8");
            } catch (Exception e) {
                return "";
            }
        }

        /** The settings in a file (src/core/platform.ts), for the page that has the copy's key alone */
        @JavascriptInterface
        public void backup(String text, String token) {
            if (copyKey.equals(token) && text != null) {
                runOnUiThread(() -> files(text));
            }
        }

        @JavascriptInterface
        public void findBackup(String token) {
            if (copyKey.equals(token)) {
                runOnUiThread(() -> files(null));
            }
        }

        @JavascriptInterface
        public void seeFiles(String token) {
            if (!copyKey.equals(token) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return;
            }
            runOnUiThread(() -> {
                try {
                    listening = true;
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + getPackageName())), FILES);
                } catch (RuntimeException e) {
                    // (a TV without that screen)
                    listening = false;
                    backedUp("none", "");
                }
            });
        }

        /** The videos kept on the device (Downloads), for the page that has the copy's key alone: one handed over ('' taken,
         * 'space' not enough room, 'failed'), all of them as JSON (window.meetubeDownloads hears each change), and one
         * taken away */
        @JavascriptInterface
        public String download(String json, String token) {
            return copyKey.equals(token) && json != null ? Downloads.download(MainActivity.this, json) : "failed";
        }

        @JavascriptInterface
        public String downloads(String token) {
            return copyKey.equals(token) ? Downloads.list(MainActivity.this) : "[]";
        }

        @JavascriptInterface
        public void removeDownload(String id, String token) {
            if (copyKey.equals(token)) {
                Downloads.remove(MainActivity.this, id);
            }
        }

        /** The YouTube link the app was opened with, once ("" when none or given already) */
        @JavascriptInterface
        public String link() {
            String given = link;
            link = "";
            return given;
        }

        /** The device has a small window for a video (Picture in picture), and the page's choice of it */
        @JavascriptInterface
        public boolean canPip() {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
        }

        @JavascriptInterface
        public void pipOnHome(boolean on) {
            pipOnHome = on;
        }

        @JavascriptInterface
        public void playOnHome(boolean on) {
            playOnHome = on;
        }

        /** The viewer asks for it from the player's menu */
        @JavascriptInterface
        public void pip() {
            runOnUiThread(MainActivity.this::enterPip);
        }

        /** Legacy mode (Mode): whether this device has it, and the way to it */
        @JavascriptInterface
        public boolean hasLegacy() {
            return Mode.offered();
        }

        @JavascriptInterface
        public void legacy() {
            runOnUiThread(() -> Mode.enter(MainActivity.this));
        }

        @JavascriptInterface
        public void exit() {
            // Exit the embedded screen to its caller instead of leaving StreamCloud's task in the background.
            runOnUiThread(() -> {
                leaving = true;
                finish();
            });
        }

        /** MeeTube's own rows on the home screen made these (JSON, src/youtube/api/home-rows.ts), on the cards' own thread;
         * a new row past the first is shown once the viewer says yes to Android's question, asked while the app is in
         * front (HomeCards rows) */
        @JavascriptInterface
        public void homeRows(String rows) {
            if (rows != null) {
                HomeCards.rows(MainActivity.this, rows, channel -> runOnUiThread(() -> {
                    if (inFront && Build.VERSION.SDK_INT >= 26) {
                        try {
                            startActivityForResult(new Intent(android.media.tv.TvContract.ACTION_REQUEST_CHANNEL_BROWSABLE)
                                    .putExtra(android.media.tv.TvContract.EXTRA_CHANNEL_ID, channel), 0);
                        } catch (Exception e) {
                            // (a home screen without the question: the row stays hidden until the viewer shows it)
                            Log.w("MeeTubeHome", "no row question: " + e);
                        }
                    }
                }));
            }
        }

        /** What a card or a row's name on the home screen opened the app with, "watch <id> <seconds>" or "page <key>",
         * once ('' none) */
        @JavascriptInterface
        public String homeLink() {
            String link = homeLink;
            homeLink = null;
            return link == null ? "" : link;
        }

        @JavascriptInterface
        public boolean listen() {
            Intent screen = voiceScreen();
            if (screen == null) {
                return false;
            }
            runOnUiThread(() -> listenOver(screen));
            return true;
        }

        /** Listening in the app, by the device's speech service (hearHere), its progress told to the page (a page that
         * shows it: window.meetubeListening); its microphone permission asked once where not granted. No such service:
         * the voice screen over the app, as listen() */
        @JavascriptInterface
        public boolean listenHere() {
            if (!hearsHere()) {
                return listen();
            }
            runOnUiThread(() -> {
                // (listening already: on as it is, a restart could draw the first one's late error on the second; the page
                // told it listens, as a page reloaded while it did has lost track of it and needs its own end)
                if (hearing) {
                    told("ready", "");
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !micGranted()) {
                    // (Android's question over the app: not left)
                    listening = true;
                    requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, MIC);
                } else {
                    hearHere();
                }
            });
            return true;
        }

        /** The listening in the app stopped (the page's Back): nothing is said to the page after it */
        @JavascriptInterface
        public void stopListening() {
            runOnUiThread(() -> {
                if (hearing) {
                    letGo();
                }
            });
        }

        /** The screen at hz (0: the TV's own rate again, after a video). always: the app's own setting is on, whatever the
         * TV's says (issue #56); else only where the TV's own setting lets apps switch it (Android 12) */
        @JavascriptInterface
        public boolean preferFrameRate(float hz, boolean always) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return false;
            }
            if (hz <= 0) {
                preferMode(0);
                return true;
            }
            Display display = screen();
            if (Math.abs(display.getMode().getRefreshRate() - hz) < 0.1f) {
                return true;
            }
            // A switch blacks the screen a moment (this HDMI has no seamless
            // one), and again on leaving: only when the user asked for it
            if (!always && (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || getSystemService(DisplayManager.class)
                    .getMatchContentFrameRateUserPreference() != DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS)) {
                return false;
            }
            // (a TV without the rate itself shows each frame evenly at twice it too: 24 at 48)
            int mode = modeAt(display, hz);
            if (mode == 0) {
                mode = modeAt(display, hz * 2);
            }
            // (none: the TV's own rate, not the one the video before asked for)
            preferMode(mode);
            return mode != 0;
        }

        /** Whether a decoder here plays this video codec (an MSE codec: avc1, vp9, av01) at this size and frame rate
         * (0: any): the page's one word on the sizes this device gets (the display does not cap them). AV1, and any
         * size past SOFTWARE_LINES, only in hardware: in software they are too slow for a TV box, whatever the decoder
         * names (4K VP9 in the emulator's software decoder dropped frames, 2026-11-02) */
        @JavascriptInterface
        public boolean decodes(String codec, int width, int height, double fps) {
            String type = videoType(codec);
            // (an upright picture before Android 9, as takes: asked of the hardware where the device has one for the
            // codec, the player's own choice; Android's software decoder takes any size and would say yes for it)
            boolean old = height > width && Build.VERSION.SDK_INT < Build.VERSION_CODES.P && decoder(type, true, new int[0], 640, 360, 0, false);
            return decoder(type, old || type.equals("video/av01") || Math.min(width, height) > SOFTWARE_LINES, new int[0], width, height, fps, false);
        }

        /** The HDR ranges the screen shows in its mode now (src/core/platform.ts hdrTypes): hdr10, hlg, hdr10+, dv,
         * commas between ("": none, and before Android 7.0). On an HDMI device it is the TV's own word (its EDID), so
         * the page asks again when the app comes back to the front */
        @JavascriptInterface
        public String hdrTypes() {
            StringBuilder names = new StringBuilder();
            for (int type : screenHdrTypes(screen())) {
                String name = type == Display.HdrCapabilities.HDR_TYPE_HDR10 ? "hdr10" : type == Display.HdrCapabilities.HDR_TYPE_HLG ? "hlg"
                        : type == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS ? "hdr10+"
                        : type == Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION ? "dv" : null;
                if (name != null && (',' + names.toString() + ',').indexOf(',' + name + ',') < 0) {
                    names.append(names.length() > 0 ? "," : "").append(name);
                }
            }
            return names.toString();
        }

        /** Whether a decoder in hardware plays this video codec (vp9, vp09, av01) in HDR in range eotf (smpte2084,
         * arib-std-b67): it names the codec's HDR profiles for the range (hdrProfiles), and takes the size at the
         * frame rate (0: any), as decodes. Software decoders are left out: 10-bit 4K is too much for a TV box's
         * processor */
        @JavascriptInterface
        public boolean decodesHdr(String codec, String eotf, int width, int height, double fps) {
            String type = videoType(codec);
            int[] profiles = hdrProfiles(type, eotf);
            return profiles != null && decoder(type, true, profiles, width, height, fps, true);
        }

        /** Which build this is: "standard", or "with_legacy" (Legacy mode inside): api/update.ts */
        @JavascriptInterface
        public String kind() {
            return BuildConfig.LEGACY ? "with_legacy" : "standard";
        }

        @JavascriptInterface
        public void netAnew() {
            Net.anew();
        }

        @JavascriptInterface
        public void keepScreenOn(boolean on) {
            runOnUiThread(() -> web.setKeepScreenOn(on));
        }

        /** Android's own keyboard for the page's text field that has the
         * focus (the page asks: a focus a script gives brings none), or
         * put away; what was asked before and has not run yet is dropped
         * (a field left at once gets no keyboard after it). Its own Back
         * puts it away with nothing told: the page learns of that by the
         * next OK or arrow that reaches it, which the keyboard would have
         * taken */
        @JavascriptInterface
        public void keyboard(boolean shown) {
            typing = shown;
            web.removeCallbacks(showKeyboard);
            web.removeCallbacks(hideKeyboard);
            web.post(shown ? showKeyboard : hideKeyboard);
        }

        @JavascriptInterface
        public String device() {
            return Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE;
        }

        /** The logos the home screen can show the app with: their ids, commas between ("": this app has one entry) */
        @JavascriptInterface
        public String homeLogos() {
            StringBuilder ids = new StringBuilder();
            for (ActivityInfo a : logoEntries()) {
                ids.append(ids.length() > 0 ? "," : "").append(a.name.substring(LOGO.length()));
            }
            return ids.toString();
        }

        /** The page asks for this logo on the home screen: shown once the app is off the screen (onStop). False:
         * there is no entry of it */
        @JavascriptInterface
        public boolean setHomeLogo(String id) {
            for (ActivityInfo a : logoEntries()) {
                if (a.name.equals(LOGO + id)) {
                    wantedLogo = id;
                    return true;
                }
            }
            return false;
        }

        @JavascriptInterface
        public boolean canListen() {
            return hearsHere() || voiceScreen() != null;
        }

        /** The display's mode for Stats for nerds, as JSON (src/core/platform.ts display): hz, width, height, rates
         * (the modes' at this size), match (the user's match-content-frame-rate choice), asked (the rate this window
         * asks for, 0 none); what the API level does not tell is left out */
        @JavascriptInterface
        public String display() {
            JSONObject o = new JSONObject();
            try {
                Display display = screen();
                o.put("hz", display.getRefreshRate());
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Display.Mode now = display.getMode();
                    o.put("width", now.getPhysicalWidth());
                    o.put("height", now.getPhysicalHeight());
                    int asked = getWindow().getAttributes().preferredDisplayModeId;
                    JSONArray rates = new JSONArray();
                    for (Display.Mode m : display.getSupportedModes()) {
                        if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()) {
                            rates.put((double) m.getRefreshRate());
                        }
                        if (asked != 0 && m.getModeId() == asked) {
                            o.put("asked", m.getRefreshRate());
                        }
                    }
                    o.put("rates", rates);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    int match = getSystemService(DisplayManager.class).getMatchContentFrameRateUserPreference();
                    o.put("match", match == DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS ? "always"
                            : match == DisplayManager.MATCH_CONTENT_FRAMERATE_SEAMLESSS_ONLY ? "seamless"
                            : match == DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER ? "never" : "unknown");
                }
            } catch (JSONException e) {
                // (a rate that is not a number: what was put so far)
            }
            return o.toString();
        }

        /** The buttons the page takes of those the remote's codes do not name: while it asks for a shortcut's (Settings ›
         * Shortcuts) every one but the system's own, else those with a shortcut, its codes, commas between ('' none):
         * the others stay the system's. A new page starts with none, as the shell does (the page tells it so before it
         * goes: MeeTube TV's restartApp) */
        @JavascriptInterface
        public void takeKeys(boolean on, String codes) {
            int[] list = new int[0];
            if (codes != null && !codes.isEmpty()) {
                String[] parts = codes.split(",");
                list = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    try {
                        list[i] = Integer.parseInt(parts[i].trim());
                    } catch (NumberFormatException e) {
                        list[i] = 0;
                    }
                }
                Arrays.sort(list);
            }
            passed = list;
            asking = on;
        }

        /** Android's name of a key code ("KEYCODE_MEDIA_RECORD"; the number for one it does not name): the page names
         * a shortcut's button by it */
        @JavascriptInterface
        public String keyCodeName(int key) {
            return KeyEvent.keyCodeToString(key);
        }

        @JavascriptInterface
        public int screenHeight() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return realLines(screen());
            }
            // (The largest mode: the UI often runs at 1080p on a 4K TV)
            int most = 0;
            for (Display.Mode m : screen().getSupportedModes()) {
                most = Math.max(most, Math.min(m.getPhysicalWidth(), m.getPhysicalHeight()));
            }
            return most;
        }
    }
}
