package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.ThemeMode;

/**
 * MEETUNE (issue #411): a Library card with no art (Downloads, History, Cached songs, Phone music,
 * New playlist): faint glass in the theme's own ink, a small round chip, and the card's line icon in
 * the middle at a fixed share of the card. No intrinsic size, so the cover's ImageView never scales
 * the icon up to fill the card (it did: the old 56dp layer set the size and centerCrop blew it up).
 */
final class StreamCloudMusicGlyphCard extends Drawable {
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable mGlyph;
    private final int mInk;
    private final boolean mLight;
    private final float mMaxGlyph;
    private LinearGradient mSheen;

    StreamCloudMusicGlyphCard(@NonNull Context context, int icon) {
        mInk = ContextCompat.getColor(context, R.color.mobile_color_on_surface) & 0x00FFFFFF;
        mLight = ThemeMode.isLight(context);
        mGlyph = context.getDrawable(icon).mutate();
        mGlyph.setTint(mInk | 0xE6000000);
        mMaxGlyph = 34 * context.getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        // the glass's light from the top left, as on MeeTube's cards; none on white, it only greys it
        mSheen = mLight ? null : new LinearGradient(b.left, b.top, b.left + b.width() * 0.7f, b.bottom,
                0x14FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        int side = Math.round(Math.min(mMaxGlyph, Math.min(b.width(), b.height()) * 0.24f));
        int cx = b.centerX();
        int cy = b.centerY();
        mGlyph.setBounds(cx - side / 2, cy - side / 2, cx - side / 2 + side, cy - side / 2 + side);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        mPaint.setShader(null);
        mPaint.setColor(mInk | (mLight ? 0x0A000000 : 0x0F000000));
        canvas.drawRect(b, mPaint);
        if (mSheen != null) {
            mPaint.setShader(mSheen);
            canvas.drawRect(b, mPaint);
            mPaint.setShader(null);
        }
        Rect g = mGlyph.getBounds();
        mPaint.setColor(mInk | (mLight ? 0x0F000000 : 0x14000000));
        canvas.drawCircle(g.exactCenterX(), g.exactCenterY(), g.width() * 0.95f, mPaint);
        mGlyph.draw(canvas);
    }

    @Override
    public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
        mGlyph.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
        mPaint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
