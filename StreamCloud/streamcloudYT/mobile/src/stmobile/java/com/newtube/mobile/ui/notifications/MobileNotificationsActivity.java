package com.newtube.mobile.ui.notifications;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager;
import com.liskovsoft.smartyoutubetv2.common.utils.LoadFailure;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.web.WebSession;
import com.liskovsoft.youtubeapi.web.WebSessionException;
import com.newtube.mobile.ui.common.Glass;
import com.newtube.mobile.ui.common.GlassChipTrack;
import com.newtube.mobile.ui.common.GlassDrawable;
import com.newtube.mobile.ui.common.GlassSource;
import com.newtube.mobile.ui.common.MobileActivity;
import com.newtube.mobile.ui.common.MobileSnackbar;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.notify.NotifyHistory;
import com.newtube.mobile.ui.signin.WebSignInSheet;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.recyclerview.widget.ItemTouchHelper;
import android.icu.text.RelativeDateTimeFormatter;
import android.icu.util.ULocale;
import android.text.format.DateUtils;
import com.newtube.mobile.ui.common.RefreshFeedback;
import com.newtube.mobile.ui.playback.MiniPlayerBridge;
import com.newtube.mobile.ui.playback.MobileMiniPlayerController;
import com.newtube.mobile.ui.signin.MobileWebSignInActivity;
import com.newtube.mobile.ui.signin.WebSignInState;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MEETUBE(notifications): the bell's inbox, as YouTube's app shows it - All / Comments / Mentions,
 * grouped Today / This week / Older. The TV sign-in is refused the inbox (HANDOFF "Notifications"),
 * so it is read as the WEB client with the web sign-in (WebSession).
 */
public class MobileNotificationsActivity extends MobileActivity implements MiniPlayerBridge.MiniHost {
    private static final String ENDPOINT = "notification/get_notification_menu";
    private static final int ALL = 0, COMMENTS = 1, MENTIONS = 2;
    private static final int[] CHIPS = {R.string.mobile_notifications_all, R.string.mobile_notifications_comments,
            R.string.mobile_notifications_mentions};

    static final class Item {
        String text, time, avatar, thumb, videoId;
        /** A community post's comment (no video): its channel's posts page opens. */
        String postChannelId;
        /** That post, which the posts page scrolls to. */
        String postId;
        boolean unread, comment, mention;
        /** A MeeTube new-upload notification (NotifyHistory): when it was posted, in ms. */
        long at;
        /** An inbox row: about when, read from its age text as the page loaded; -1 when unread. */
        long when = -1;
    }

    /** MeeTube's own new-upload notifications still to merge into All, newest first. */
    private final List<Item> mUploads = new ArrayList<>();
    private static final Pattern AGO = Pattern.compile("(\\d+)\\s*(second|minute|hour|day|week|month|year)");

    private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private final List<Item> mItems = new ArrayList<>();
    private final Adapter mAdapter = new Adapter();
    private LinearLayout mChips;
    private RecyclerView mList;
    private SwipeRefreshLayout mSwipe;
    private ProgressBar mProgress;
    private View mState;
    private MobileMiniPlayerController mMiniPlayer;
    private int mFilter = ALL;
    @Nullable private String mNext;
    private boolean mLoading;
    private int mGeneration;
    private final androidx.activity.result.ActivityResultLauncher<Intent> mWebSignIn = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> load(true));

    private static final String EXTRA_HISTORY = "history";
    /** The history page: MeeTube's own new-upload notifications of the last day (NotifyHistory). */
    private boolean mHistory;

    public static void open(Context context) {
        context.startActivity(new Intent(context, MobileNotificationsActivity.class));
    }

    /** The history page, for the new-uploads summary notification. */
    public static Intent historyIntent(Context context) {
        return new Intent(context, MobileNotificationsActivity.class).putExtra(EXTRA_HISTORY, true);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_mobile_notifications);
        // With a parent: without one, addTop() clears the back stack and Back closes the app.
        ViewManager.instance(this).register(MobileNotificationsActivity.class, MobileNotificationsActivity.class,
                com.newtube.mobile.ui.browse.MobileBrowseActivity.class);
        registerBackHandler(this::finish, () -> true);
        findViewById(R.id.mobile_notif_back).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        mChips = findViewById(R.id.mobile_notif_chips);
        mList = findViewById(R.id.mobile_notif_list);
        mSwipe = findViewById(R.id.mobile_notif_swipe);
        mProgress = findViewById(R.id.mobile_notif_progress);
        mState = findViewById(R.id.mobile_page_load_state);
        // A bell in frosted glass instead of the shared plain empty icon.
        findViewById(R.id.mobile_page_load_state_icon).setVisibility(View.GONE);
        View glass = getLayoutInflater().inflate(R.layout.mobile_notif_state_icon, (ViewGroup) mState, false);
        ((ViewGroup) mState).addView(glass, 0);
        Glass.blur((com.newtube.mobile.ui.common.GlassView) glass, findViewById(R.id.mobile_notif_source));
        LinearLayoutManager layout = new LinearLayoutManager(this);
        mList.setLayoutManager(layout);
        mList.setAdapter(mAdapter);
        mList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (!mLoading && mNext != null && layout.findLastVisibleItemPosition() >= mAdapter.getItemCount() - 4) {
                    load(false);
                }
            }
        });
        mSwipe.setOnRefreshListener(() -> {
            RefreshFeedback.play(mSwipe);
            load(true);
        });
        mHistory = getIntent().getBooleanExtra(EXTRA_HISTORY, false);
        if (mHistory) {
            setupHistory();
        } else {
            setupChips();
            // New-upload notifications sit in All now (merged by time), so no New Videos pill; the
            // page itself stays, for the new-uploads summary notification.
            findViewById(R.id.mobile_notif_history).setVisibility(View.GONE);
            findViewById(R.id.mobile_notif_account).setOnClickListener(v -> pickAccount());
            showAccount();
        }
        // MEETUBE(glass): the top bar frosts the list under it, as Settings'; edge to edge, the
        // frost runs up under the status bar and the list scrolls under the gesture bar.
        Glass.blur((com.newtube.mobile.ui.common.GlassView) findViewById(R.id.mobile_notif_bar),
                findViewById(R.id.mobile_notif_source));
        underBars(findViewById(R.id.mobile_notif_bar), GROW, KEEP);
        underBars(mList, PAD, PAD);
        underBars(findViewById(R.id.mobile_notif_chip_track), MARGIN, KEEP);
        underBars(findViewById(R.id.mobile_notif_chips_scroll), MARGIN, KEEP);
        underBars(findViewById(R.id.mobile_mini_player), KEEP, MARGIN);
        mSwipe.setProgressViewEndTarget(false, Math.round(160 * getResources().getDisplayMetrics().density));
        mMiniPlayer = new MobileMiniPlayerController(this);
        load(true);
    }

    @Override
    protected boolean drawsUnderStatusBar() {
        return true; // MEETUBE(edge to edge)
    }

    /** The app's chips, as Search's: a glass segment or glass pills (Settings > Customization > Chips style). */
    private void setupChips() {
        GlassSource source = findViewById(R.id.mobile_notif_source);
        GlassChipTrack track = findViewById(R.id.mobile_notif_chip_track);
        if (Glass.chipStyle(this) == Glass.CHIPS_SEGMENT) {
            List<CharSequence> labels = new ArrayList<>();
            for (int label : CHIPS) labels.add(getString(label));
            track.setGlassSource(source);
            track.setChips(labels);
            track.setOnPicked(this::pickFilter);
            track.setSelected(mFilter);
            track.setVisibility(View.VISIBLE);
            return;
        }
        for (int i = 0; i < CHIPS.length; i++) {
            TextView chip = (TextView) getLayoutInflater().inflate(R.layout.mobile_search_chip, mChips, false);
            chip.setText(CHIPS[i]);
            GlassDrawable.applyPage(chip, source, 0);
            chip.setTag(R.id.mobile_notif_chips, chip.getBackground());
            int filter = i;
            chip.setOnClickListener(v -> pickFilter(filter));
            mChips.addView(chip);
        }
        findViewById(R.id.mobile_notif_chips_scroll).setVisibility(View.VISIBLE);
        paintPills();
    }

    /** The account's avatar (the person glyph signed out); its picker says the inbox is read with it. */
    private void showAccount() {
        WebSignInSheet.loadAvatar(this, findViewById(R.id.mobile_notif_account),
                WebSignInState.isSignedIn(this) ? WebSignInState.accountPhoto(this) : null);
    }

    private void pickAccount() {
        if (!WebSignInState.isSignedIn(this)) {
            mWebSignIn.launch(new Intent(this, MobileWebSignInActivity.class));
            return;
        }
        WebSignInSheet.pickAccount(this, () -> {
            showAccount();
            load(true);
        }, () -> mWebSignIn.launch(WebSignInSheet.addAccountIntent(this)), R.string.mobile_notifications_account_note);
    }

    private void setupHistory() {
        ((TextView) findViewById(R.id.mobile_notif_title)).setText(R.string.mobile_notifications_history);
        findViewById(R.id.mobile_notif_history).setVisibility(View.GONE);
        findViewById(R.id.mobile_notif_account).setVisibility(View.GONE);
        View clear = findViewById(R.id.mobile_notif_clear);
        clear.setVisibility(View.VISIBLE);
        clear.setOnClickListener(v -> {
            if (mItems.isEmpty()) return;
            Haptics.watch(new MaterialAlertDialogBuilder(this, R.style.MobileAlertDialog)
                    .setMessage(R.string.mobile_notifications_history_clear_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.mobile_notifications_history_clear, (dialog, which) -> {
                        NotifyHistory.clear(this);
                        load(true);
                    })
                    .show());
        });
        // No chips here: the bar is the title alone, and the list starts right under it.
        float density = getResources().getDisplayMetrics().density;
        findViewById(R.id.mobile_notif_bar).getLayoutParams().height = Math.round(76 * density);
        mList.setPadding(mList.getPaddingLeft(), Math.round(56 * density), mList.getPaddingRight(), mList.getPaddingBottom());
        // Swipe a row away to delete it.
        new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
                return false;
            }

            @Override
            public int getSwipeDirs(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder holder) {
                return holder.getItemViewType() == 1 ? super.getSwipeDirs(view, holder) : 0;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
                Object row = mAdapter.row(holder.getBindingAdapterPosition());
                if (!(row instanceof Item)) return;
                NotifyHistory.remove(MobileNotificationsActivity.this, ((Item) row).videoId);
                mItems.remove(row);
                mAdapter.rebuild();
                MobileSnackbar.show(MobileNotificationsActivity.this, R.string.mobile_notifications_history_deleted);
            }
        }).attachToRecyclerView(mList);
    }

    private void loadHistory() {
        mLoading = false;
        mNext = null;
        mSwipe.setRefreshing(false);
        mItems.clear();
        mItems.addAll(uploads());
        mAdapter.rebuild();
    }

    /** MeeTube's new-upload notifications, newest first. */
    private List<Item> uploads() {
        List<Item> items = new ArrayList<>();
        for (NotifyHistory.Entry entry : NotifyHistory.all(this)) {
            Item item = new Item();
            item.text = entry.channel.isEmpty() ? entry.title : entry.channel + ": " + entry.title;
            item.time = DateUtils.getRelativeTimeSpanString(entry.at, System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS).toString();
            item.thumb = "https://i.ytimg.com/vi/" + entry.videoId + "/mqdefault.jpg";
            // MEETUBE(issue #531): the channel's avatar, kept when its notification was posted
            item.avatar = com.newtube.mobile.ui.common.ChannelAvatars.get(this, null, entry.channel);
            item.videoId = entry.videoId;
            item.at = entry.at;
            items.add(item);
        }
        items.sort((a, b) -> Long.compare(b.at, a.at));
        NotifyHistory.markSeen(this); // MEETUBE(issue #541): the bell's badge starts over
        return items;
    }

    private static final RelativeDateTimeFormatter.RelativeUnit[] UNITS = {
            RelativeDateTimeFormatter.RelativeUnit.SECONDS, RelativeDateTimeFormatter.RelativeUnit.MINUTES,
            RelativeDateTimeFormatter.RelativeUnit.HOURS, RelativeDateTimeFormatter.RelativeUnit.DAYS,
            RelativeDateTimeFormatter.RelativeUnit.WEEKS, RelativeDateTimeFormatter.RelativeUnit.MONTHS,
            RelativeDateTimeFormatter.RelativeUnit.YEARS};
    private static final long[] UNIT_MS = {1_000L, 60_000L, 3_600_000L, 86_400_000L, 7 * 86_400_000L,
            30 * 86_400_000L, 365 * 86_400_000L};
    private static final Pattern NUMBER = Pattern.compile("\\p{Nd}+");

    /** The words YouTube writes ages in: those of the hl the inbox is asked in. */
    private static RelativeDateTimeFormatter ageWords() {
        String lang = com.liskovsoft.googlecommon.common.locale.LocaleManager.instance().getLanguage();
        return RelativeDateTimeFormatter.getInstance(
                ULocale.forLanguageTag(lang != null ? lang : Locale.getDefault().toLanguageTag()));
    }

    /** Text without its digits and spaces, so "3 giờ trước" and ICU's "3 giờ trước" compare equal. */
    private static String bare(String text) {
        return text.replaceAll("[\\p{Nd}\\s\\p{Z}]+", "").toLowerCase(Locale.ROOT);
    }

    /**
     * "3 hours ago" -> about when, in ms; -1 when the text says no age it knows.
     * MEETUBE(#552): another language's "3 giờ trước" is read with ICU's words for that language,
     * which are the CLDR ones YouTube writes too.
     */
    static long ago(@Nullable String time, long now, @Nullable RelativeDateTimeFormatter words) {
        if (time == null) return -1;
        String t = time.toLowerCase(Locale.ROOT);
        if (t.contains("just now")) return now;
        Matcher m = AGO.matcher(t);
        if (!m.find()) {
            Matcher number = NUMBER.matcher(time);
            if (words == null || !number.find()) return -1;
            long n = Long.parseLong(number.group());
            String text = bare(time);
            for (int i = 0; i < UNITS.length; i++) {
                if (text.equals(bare(words.format(n, RelativeDateTimeFormatter.Direction.LAST, UNITS[i])))) {
                    return now - n * UNIT_MS[i];
                }
            }
            return -1;
        }
        long n = Long.parseLong(m.group(1));
        long unit;
        switch (m.group(2)) {
            case "second": unit = 1_000L; break;
            case "minute": unit = 60_000L; break;
            case "hour": unit = 3_600_000L; break;
            case "day": unit = 86_400_000L; break;
            case "week": unit = 7 * 86_400_000L; break;
            case "month": unit = 30 * 86_400_000L; break;
            default: unit = 365 * 86_400_000L; break;
        }
        return now - n * unit;
    }

    /**
     * The inbox page with the uploads newer than its last row put in by time; with no page after it,
     * the rest of them go at the end. Rows whose age can't be read keep the time of the row before.
     * MEETUBE(#552): a page with no age it can read at all gets the uploads on top, where new
     * videos belong, instead of at the very bottom of the list.
     */
    private List<Item> withUploads(List<Item> page, boolean last) {
        long now = System.currentTimeMillis();
        RelativeDateTimeFormatter words = ageWords();
        List<Item> out = new ArrayList<>();
        long at = now;
        boolean read = false;
        for (Item item : page) {
            item.when = ago(item.time, now, words);
            if (item.when >= 0) {
                at = item.when;
                read = true;
            }
            while (!mUploads.isEmpty() && mUploads.get(0).at >= at) out.add(mUploads.remove(0));
            out.add(item);
        }
        if (!read && !page.isEmpty()) {
            out.addAll(0, mUploads);
            mUploads.clear();
        }
        if (last) {
            out.addAll(mUploads);
            mUploads.clear();
        }
        return out;
    }

    private void pickFilter(int filter) {
        mFilter = filter;
        paintPills();
        mAdapter.rebuild();
        mList.scrollToPosition(0);
    }

    /** The picked pill is the solid light pill, the rest glass (Search's pills). */
    private void paintPills() {
        for (int i = 0; i < mChips.getChildCount(); i++) {
            TextView chip = (TextView) mChips.getChildAt(i);
            boolean picked = i == mFilter;
            if (picked) {
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(18 * getResources().getDisplayMetrics().density);
                bg.setColor(GlassDrawable.pickedPill(this));
                chip.setBackground(bg);
            } else {
                chip.setBackground((android.graphics.drawable.Drawable) chip.getTag(R.id.mobile_notif_chips));
            }
            chip.setTextColor(picked ? GlassDrawable.pickedInk(this) : GlassDrawable.pageInk(this));
        }
    }

    private void load(boolean first) {
        if (!first && (mLoading || mNext == null)) return;
        int generation = ++mGeneration;
        mLoading = true;
        mState.setVisibility(View.GONE);
        if (mHistory) {
            loadHistory();
            return;
        }
        if (!WebSignInState.isSignedIn(this)) {
            mLoading = false;
            mSwipe.setRefreshing(false);
            if (!NotifyHistory.all(this).isEmpty()) { // no inbox, but MeeTube's own upload alerts still show
                mNext = null;
                mItems.clear();
                mItems.addAll(uploads());
                mAdapter.rebuild();
                return;
            }
            showMessage(R.string.mobile_notifications_signin, R.string.mobile_web_signin_google,
                    () -> mWebSignIn.launch(new Intent(this, MobileWebSignInActivity.class)));
            return;
        }
        if (first && mItems.isEmpty() && !mSwipe.isRefreshing()) mProgress.setVisibility(View.VISIBLE);
        String token = first ? null : mNext;
        mWorker.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                if (token == null) body.put("notificationsMenuRequestType", "NOTIFICATIONS_MENU_REQUEST_TYPE_INBOX");
                else body.put("ctoken", token);
                JSONObject response = WebSession.post(ENDPOINT, body);
                if (com.liskovsoft.smartyoutubetv2.tv.BuildConfig.DEBUG && token == null) {
                    // Debug only: the inbox's shape, to check the parser (no credentials in a response).
                    try (java.io.FileWriter out = new java.io.FileWriter(new java.io.File(getFilesDir(), "notifications.json"))) {
                        out.write(response.toString(1));
                    }
                }
                List<Item> page = new ArrayList<>();
                String[] next = {null};
                walk(response, page, next);
                runOnUiThread(() -> {
                    if (generation != mGeneration || isDestroyed()) return;
                    loaded(first, page, next[0]);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (generation != mGeneration || isDestroyed()) return;
                    failed(first, e);
                });
            }
        });
    }

    private void loaded(boolean first, List<Item> page, @Nullable String next) {
        mLoading = false;
        mProgress.setVisibility(View.GONE);
        mSwipe.setRefreshing(false);
        if (first) {
            mItems.clear();
            mUploads.clear();
            mUploads.addAll(uploads());
        }
        mNext = page.isEmpty() ? null : next;
        mItems.addAll(withUploads(page, mNext == null));
        mAdapter.rebuild();
    }

    private void failed(boolean first, Exception e) {
        mLoading = false;
        mProgress.setVisibility(View.GONE);
        mSwipe.setRefreshing(false);
        if (!first && !mItems.isEmpty()) {
            mNext = null;
            return;
        }
        if (e instanceof WebSessionException && ((WebSessionException) e).getKind() == WebSessionException.Kind.NOT_SIGNED_IN) {
            showMessage(R.string.mobile_notifications_signin, R.string.mobile_web_signin_google,
                    () -> mWebSignIn.launch(new Intent(this, MobileWebSignInActivity.class)));
            return;
        }
        int state = LoadFailure.classify(this, e);
        showMessage(state == LoadFailure.NO_CONNECTION ? R.string.mobile_empty_no_connection
                : R.string.mobile_page_load_error, 0, () -> load(true));
    }

    /** The page's empty/error state; {@code action} 0 keeps the button's own label (Try again). */
    private void showMessage(int message, int action, Runnable onAction) {
        ((TextView) findViewById(R.id.mobile_page_load_state_message)).setText(message);
        TextView button = findViewById(R.id.mobile_page_load_state_action);
        button.setVisibility(mHistory ? View.GONE : View.VISIBLE);
        if (action != 0) button.setText(action);
        button.setOnClickListener(v -> onAction.run());
        mState.setVisibility(View.VISIBLE);
    }

    // ponytail: a generic walk for every notificationRenderer and the continuation's ctoken, so the
    // first page, its continuations and small shape changes all parse the same way.
    private static void walk(Object node, List<Item> out, String[] next) {
        if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int i = 0; i < array.length(); i++) walk(array.opt(i), out, next);
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            JSONObject renderer = object.optJSONObject("notificationRenderer");
            if (renderer != null) {
                Item item = item(renderer);
                if (item != null) out.add(item);
                return;
            }
            if (object.has("ctoken") && next[0] == null) next[0] = object.optString("ctoken", null);
            for (java.util.Iterator<String> keys = object.keys(); keys.hasNext(); ) walk(object.opt(keys.next()), out, next);
        }
    }

    @Nullable
    private static Item item(JSONObject renderer) {
        Item item = new Item();
        item.text = text(renderer.opt("shortMessage"));
        if (item.text == null) return null;
        item.time = text(renderer.opt("sentTimeText"));
        item.avatar = image(renderer.optJSONObject("thumbnail"));
        item.thumb = image(renderer.optJSONObject("videoThumbnail"));
        item.unread = !renderer.optBoolean("read", true);
        JSONObject endpoint = renderer.optJSONObject("navigationEndpoint");
        String url = "";
        if (endpoint != null) {
            JSONObject watch = endpoint.optJSONObject("watchEndpoint");
            if (watch == null) watch = endpoint.optJSONObject("reelWatchEndpoint");
            if (watch != null) item.videoId = watch.optString("videoId", null);
            JSONObject inbox = endpoint.optJSONObject("getCommentsFromInboxCommand");
            if (inbox != null) {
                item.comment = true; // a reply, heart or comment on the user's comment
                if (item.videoId == null) item.videoId = inbox.optString("videoId", null);
                if (item.videoId == null) {
                    item.postChannelId = inbox.optString("externalChannelId", null);
                    item.postId = inbox.optString("postId", null);
                }
            }
            JSONObject meta = endpoint.optJSONObject("commandMetadata");
            JSONObject web = meta != null ? meta.optJSONObject("webCommandMetadata") : null;
            if (web != null && web.has("url")) url = web.optString("url", "");
        }
        String lower = item.text.toLowerCase(Locale.ROOT);
        item.mention = lower.contains("mentioned you") || lower.contains("@you");
        item.comment = item.comment || item.mention || url.contains("lc=") || lower.contains("comment") || lower.contains("replied");
        if (item.videoId == null && item.postChannelId == null) {
            JSONObject browse = endpoint != null ? endpoint.optJSONObject("browseEndpoint") : null;
            String[] post = post(url, browse != null ? browse.optString("params", null) : null);
            if (post != null) {
                item.postChannelId = post[0];
                item.postId = post[1];
            }
        }
        return item;
    }

    private static final Pattern POST_URL = Pattern.compile("^/post/([\\w-]+)");
    private static final Pattern COMMUNITY_URL = Pattern.compile("^/channel/(UC[\\w-]{22})/(?:community|posts)\\?lb=([\\w-]+)");
    private static final Pattern CHANNEL_ID = Pattern.compile("UC[\\w-]{22}");

    /**
     * A channel's new post ({channel id, post id}) or null. YouTube links it as /post/ID, whose
     * browse params (protobuf, base64) carry the channel id, or as the older /channel/UC../community?lb=ID.
     */
    @Nullable
    static String[] post(@Nullable String url, @Nullable String params) {
        if (url == null) return null;
        Matcher community = COMMUNITY_URL.matcher(url);
        if (community.find()) return new String[] {community.group(1), community.group(2)};
        Matcher post = POST_URL.matcher(url);
        if (!post.find() || params == null) return null;
        try {
            byte[] bytes = android.util.Base64.decode(java.net.URLDecoder.decode(params, "UTF-8"),
                    android.util.Base64.URL_SAFE);
            Matcher channel = CHANNEL_ID.matcher(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1));
            return channel.find() ? new String[] {channel.group(), post.group(1)} : null;
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private static String text(@Nullable Object value) {
        if (!(value instanceof JSONObject)) return null;
        JSONObject object = (JSONObject) value;
        if (object.has("simpleText")) return object.optString("simpleText");
        JSONArray runs = object.optJSONArray("runs");
        if (runs == null) return null;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run != null) text.append(run.optString("text"));
        }
        return text.toString();
    }

    @Nullable
    private static String image(@Nullable JSONObject holder) {
        JSONArray thumbs = holder != null ? holder.optJSONArray("thumbnails") : null;
        if (thumbs == null || thumbs.length() == 0) return null;
        String url = thumbs.optJSONObject(thumbs.length() - 1).optString("url", null);
        return url != null && url.startsWith("//") ? "https:" + url : url;
    }

    /** A row's group by when it was posted: an upload's own time, an inbox row's read age. */
    private static int groupOf(long at) {
        long age = System.currentTimeMillis() - at;
        return age < 86_400_000L ? 0 : age < 7 * 86_400_000L ? 1 : 2;
    }


    private static final int[] GROUPS = {R.string.mobile_notifications_today, R.string.mobile_notifications_week,
            R.string.mobile_notifications_older};

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        /** Integer = a group header's string, Item = a row. */
        private final List<Object> mRows = new ArrayList<>();

        Object row(int position) {
            return position >= 0 && position < mRows.size() ? mRows.get(position) : null;
        }

        void rebuild() {
            mRows.clear();
            int last = -2;
            for (Item item : mItems) {
                if (mFilter == COMMENTS && !item.comment || mFilter == MENTIONS && !item.mention) continue;
                int group = mHistory ? -1 : item.at > 0 ? groupOf(item.at)
                        : item.when >= 0 ? groupOf(item.when) : -1;
                if (group >= 0 && group != last) mRows.add(GROUPS[group]);
                last = group;
                mRows.add(item);
            }
            notifyDataSetChanged();
            if (mRows.isEmpty() && !mLoading) {
                showMessage(mHistory ? R.string.mobile_notifications_history_empty
                        : R.string.mobile_notifications_empty, 0, () -> load(true));
            } else if (!mRows.isEmpty()) {
                mState.setVisibility(View.GONE);
            }
        }

        @Override public int getItemCount() { return mRows.size(); }

        @Override public int getItemViewType(int position) { return mRows.get(position) instanceof Item ? 1 : 0; }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View view;
            if (type == 1) {
                view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mobile_notification, parent, false);
            } else {
                TextView header = new TextView(parent.getContext());
                float density = parent.getResources().getDisplayMetrics().density;
                header.setPadding((int) (16 * density), (int) (14 * density), (int) (16 * density), (int) (6 * density));
                header.setTextSize(17);
                header.setTypeface(header.getTypeface(), android.graphics.Typeface.BOLD);
                header.setTextColor(ContextCompat.getColor(parent.getContext(), R.color.mobile_color_on_surface));
                view = header;
            }
            return new RecyclerView.ViewHolder(view) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object row = mRows.get(position);
            if (!(row instanceof Item)) {
                ((TextView) holder.itemView).setText((Integer) row);
                return;
            }
            Item item = (Item) row;
            View view = holder.itemView;
            ((TextView) view.findViewById(R.id.notif_text)).setText(item.text);
            ((TextView) view.findViewById(R.id.notif_time)).setText(item.time);
            view.findViewById(R.id.notif_dot).setVisibility(item.unread ? View.VISIBLE : View.INVISIBLE);
            ImageView avatar = view.findViewById(R.id.notif_avatar);
            avatar.setVisibility((mHistory || item.at > 0) && item.avatar == null ? View.GONE : View.VISIBLE);
            Glide.with(avatar).load(item.avatar).circleCrop().placeholder(R.drawable.bg_notification_avatar).into(avatar);
            ImageView thumb = view.findViewById(R.id.notif_thumb);
            thumb.setVisibility(item.thumb != null ? View.VISIBLE : View.GONE);
            int corner = Math.round(10 * view.getResources().getDisplayMetrics().density);
            if (item.thumb != null) Glide.with(thumb).load(item.thumb).transform(new CenterCrop(), new RoundedCorners(corner)).into(thumb);
            view.setOnClickListener(item.videoId == null && item.postChannelId == null ? null : v -> {
                item.unread = false;
                notifyItemChanged(holder.getBindingAdapterPosition());
                if (item.videoId != null) {
                    // The thumbnail grows into the player, as a feed card's does.
                    com.newtube.mobile.ui.playback.PlayerTransitionBridge.prepare(thumb);
                    PlaybackPresenter.instance(MobileNotificationsActivity.this).openVideo(item.videoId);
                } else {
                    com.newtube.mobile.ui.channel.MobileChannelPostsActivity.open(MobileNotificationsActivity.this,
                            item.postChannelId, null, item.postId);
                }
            });
        }
    }

    @Override protected void onResume() {
        super.onResume();
        MiniPlayerBridge.registerMiniHost(this);
        if (mMiniPlayer != null) mMiniPlayer.sync(false);
        if (!mHistory) showAccount();
    }

    @Override protected void onPause() {
        if (mMiniPlayer != null) mMiniPlayer.onHostPause();
        super.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        if (mMiniPlayer != null) mMiniPlayer.onHostStop();
    }

    @Override protected void onDestroy() {
        ++mGeneration;
        mWorker.shutdownNow();
        MiniPlayerBridge.unregisterMiniHost(this);
        super.onDestroy();
    }

    @Override public boolean prepareMiniPlayerForHandoff(Runnable onDrawn) {
        return mMiniPlayer != null && mMiniPlayer.prepareForHandoff(onDrawn);
    }

    @Override public void syncMiniCard() { if (mMiniPlayer != null) mMiniPlayer.sync(false); }

    @Override public Class<?> getMiniHostViewClass() { return MobileNotificationsActivity.class; }
    @Override public int getMiniCardBottomOffsetPx() { return 0; }
    @Override
    protected boolean shouldInsetContentForNavigationBar() {
        return false; // MEETUBE(edge to edge): the list scrolls under the gesture bar
    }
}
