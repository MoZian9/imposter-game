package com.mozian.imposter

import androidx.compose.runtime.Composable
import com.mozian.imposter.ui.ArabicApp
import com.mozian.imposter.ui.ImposterTheme

/**
 * Every render goes through here, in the same order the app itself uses: theme, then the Arabic
 * lock. Without the lock a snapshot draws left-to-right and shows a mirror of the real screen -
 * the back arrow on the right when the phone puts it on the left - which is worse than no render
 * at all, because it looks like proof.
 */
@Composable
fun Shot(content: @Composable () -> Unit) {
    ImposterTheme { ArabicApp { content() } }
}
