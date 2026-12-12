package com.streamcloud.app.ui.haptics

import android.view.HapticFeedbackConstants
import android.view.View

/** Uses Android's standard, user-settings-aware click feedback. */
fun View.performSystemClickHaptic() {
    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
}
