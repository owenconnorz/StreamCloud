package com.newtube.mobile.ui.signin;

import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;

import com.newtube.mobile.ui.browse.AccountsSheet;

/** Opens the YouTube account manager when Music asks to sign out of the shared account. */
public final class SharedYouTubeAccountActivity extends ComponentActivity {
    public static final String EXTRA_SELECT_AUTH_USER = "select_auth_user";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getIntent().hasExtra(EXTRA_SELECT_AUTH_USER)) {
            OneAccount.selectWebAccount(this, getIntent().getIntExtra(EXTRA_SELECT_AUTH_USER, -1));
            finish();
            return;
        }
        TextView title = new TextView(this);
        title.setText("Manage your Google account");
        title.setTextSize(18);
        title.setPadding(24, 24, 24, 24);
        FrameLayout content = new FrameLayout(this);
        content.addView(title);
        setContentView(content);
        AccountsSheet.show(this, this::finish);
    }
}
