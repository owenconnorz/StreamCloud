package com.streamcloud.app.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemDynamicThemeTest {

    @Test
    fun systemDynamicThemeRequiresGlobalDynamicSetting() {
        assertFalse(
            shouldUseSystemDynamicTheme(
                dynamicColorEnabled = false,
                supportsDynamic = true,
            ),
        )
        assertTrue(
            shouldUseSystemDynamicTheme(
                dynamicColorEnabled = true,
                supportsDynamic = true,
            ),
        )
    }

    @Test
    fun systemDynamicThemeDoesNotApplyWhenDeviceDoesNotSupportDynamic() {
        assertFalse(
            shouldUseSystemDynamicTheme(
                dynamicColorEnabled = true,
                supportsDynamic = false,
            ),
        )
    }
}
