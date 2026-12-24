package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.misc.DiagnosticLog;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.youtubeapi.service.YouTubeSignInService;

/**
 * MEETUBE(report): what Send log opens. A frosted form that fills the repo's own bug or feature
 * template on GitHub (the browser posts it under the person's account; the app holds no token).
 * A link can't carry a file, so the log file is shared separately from the form, and Copy puts the
 * whole report on the clipboard for anywhere else.
 */
public final class ReportForm {
    private static final String NEW_ISSUE = "https://github.com/yashoncode/meetube/issues/new";
    private static final String APP = "MeeTube (phone or tablet)";

    private ReportForm() {
    }

    public static void show(Context context) {
        if (!(context instanceof Activity)) {
            DiagnosticLog.share(context);
            return;
        }
        Activity activity = (Activity) context;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity, R.style.MobileCastCodeDialog);
        View form = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_mobile_report, null);
        RadioGroup kind = form.findViewById(R.id.report_kind);
        EditText title = form.findViewById(R.id.report_title);
        TextInputLayout bodyLayout = form.findViewById(R.id.report_body_layout);
        EditText body = form.findViewById(R.id.report_body);
        TextInputLayout extraLayout = form.findViewById(R.id.report_extra_layout);
        EditText extra = form.findViewById(R.id.report_extra);
        CheckBox phone = form.findViewById(R.id.report_phone);
        TextView phoneSummary = form.findViewById(R.id.report_phone_summary);
        View logBox = form.findViewById(R.id.report_log_box);
        Details details = new Details(activity);
        phoneSummary.setText(details.summary());
        phone.setOnCheckedChangeListener((v, on) -> phoneSummary.setAlpha(on ? 1f : 0.4f));
        form.findViewById(R.id.report_log_share).setOnClickListener(v -> DiagnosticLog.share(activity));
        Runnable kindChanged = () -> {
            boolean bug = kind.getCheckedRadioButtonId() == R.id.report_bug;
            bodyLayout.setHint(activity.getString(bug ? R.string.mobile_report_what_happened : R.string.mobile_report_what_idea));
            extraLayout.setHint(activity.getString(bug ? R.string.mobile_report_video : R.string.mobile_report_how_use));
            extra.setInputType(bug ? android.text.InputType.TYPE_TEXT_VARIATION_URI | android.text.InputType.TYPE_CLASS_TEXT
                    : android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            logBox.setVisibility(bug ? View.VISIBLE : View.GONE);
        };
        kind.setOnCheckedChangeListener((group, id) -> kindChanged.run());
        kindChanged.run();

        AlertDialog dialog = Haptics.watch(builder
                .setTitle(R.string.mobile_report_heading)
                .setView(form)
                .setPositiveButton(R.string.mobile_report_open, null)
                .setNeutralButton(R.string.mobile_report_copy, null)
                .create());
        SheetGlass.alwaysGlass(dialog);
        java.util.function.Supplier<Report> read = () -> new Report(kind.getCheckedRadioButtonId() == R.id.report_bug,
                title.getText().toString().trim(), body.getText().toString().trim(), extra.getText().toString().trim(),
                phone.isChecked() ? details : null);
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Report report = read.get();
                if (report.body.isEmpty()) {
                    bodyLayout.setError(activity.getString(R.string.mobile_report_needs_text));
                    body.requestFocus();
                    return;
                }
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(report.url())));
                    dialog.dismiss();
                } catch (ActivityNotFoundException e) {
                    MessageHelpers.showMessage(activity, R.string.mobile_report_no_browser);
                }
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(ClipData.newPlainText("MeeTube report", read.get().markdown()));
                MessageHelpers.showMessage(activity, R.string.mobile_report_copied);
            });
        });
        body.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                bodyLayout.setError(null);
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        dialog.show();
    }

    /** Phone details read once when the form opens, shown in it so nothing is sent unseen. */
    static final class Details {
        final String version;
        final String device;
        final String signedIn;
        final String network;

        Details(String version, String device, String signedIn, String network) {
            this.version = version;
            this.device = device;
            this.signedIn = signedIn;
            this.network = network;
        }

        Details(Context context) {
            this(AppInfoHelpers.getAppVersionName(context).split(" ")[0], // "3.7.0 Fuego": GitHub asks for the number
                    Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE,
                    signedIn(), network(context));
        }

        String summary() {
            return "MeeTube " + version + " · " + device
                    + (signedIn == null ? "" : " · " + ("Yes".equals(signedIn) ? "signed in" : "signed out"))
                    + " · " + network;
        }

        private static String signedIn() {
            try {
                return YouTubeSignInService.instance().isSigned() ? "Yes" : "No";
            } catch (RuntimeException e) {
                return null;
            }
        }

        private static String network(Context context) {
            try {
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Mobile data";
            } catch (RuntimeException e) {
                // fall through
            }
            return "Not sure";
        }
    }

    /** One issue, as the query string GitHub's issue forms prefill from (each key is a field id). */
    static final class Report {
        final boolean bug;
        final String title;
        final String body;
        final String extra;
        final Details details;

        Report(boolean bug, String title, String body, String extra, Details details) {
            this.bug = bug;
            this.title = title;
            this.body = body;
            this.extra = extra;
            this.details = details;
        }

        String fullTitle() {
            String name = !title.isEmpty() ? title : body.split("\n", 2)[0];
            if (name.length() > 70) name = name.substring(0, 70) + "…";
            return (bug ? "[Bug]: " : "[Feature]: ") + name;
        }

        String url() {
            Uri.Builder b = Uri.parse(NEW_ISSUE).buildUpon()
                    .appendQueryParameter("template", bug ? "1-bug_report.yml" : "2-feature-request.yml")
                    .appendQueryParameter("title", fullTitle())
                    .appendQueryParameter("app", APP);
            if (bug) {
                b.appendQueryParameter("what-happened", body);
                if (!extra.isEmpty()) b.appendQueryParameter("video", extra);
                if (details != null) {
                    b.appendQueryParameter("app-version", details.version)
                            .appendQueryParameter("device", details.device)
                            .appendQueryParameter("network", details.network);
                    if (details.signedIn != null) b.appendQueryParameter("signed-in", details.signedIn);
                }
            } else {
                b.appendQueryParameter("what", body);
                if (!extra.isEmpty()) b.appendQueryParameter("why", extra);
                if (details != null) b.appendQueryParameter("extra", "MeeTube " + details.version + ", " + details.device);
            }
            return b.build().toString();
        }

        /** The same report as text, for Copy. */
        String markdown() {
            StringBuilder out = new StringBuilder("## ").append(fullTitle()).append("\n\n").append(body).append('\n');
            if (!extra.isEmpty()) out.append('\n').append(extra).append('\n');
            if (details != null) {
                out.append("\n---\n**Environment**\n- App: MeeTube ").append(details.version)
                        .append("\n- Device: ").append(details.device).append("\n- Network: ").append(details.network);
                if (details.signedIn != null) out.append("\n- Signed in: ").append(details.signedIn);
                out.append('\n');
            }
            return out.toString();
        }
    }
}
