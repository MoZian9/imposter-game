package com.mozian.imposter

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.mozian.imposter.data.Api
import com.mozian.imposter.ui.AppState
import com.mozian.imposter.ui.HomeScreen
import com.mozian.imposter.ui.ImposterTheme
import org.junit.Rule
import org.junit.Test

/** The same screens on a short phone, so a layout cannot pass on one height only. */
class SmallSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        // a real short phone: 360 x 640 dp (720 x 1280 px at xhdpi), not just a narrower one
        deviceConfig = DeviceConfig.NEXUS_5.copy(
            softButtons = false,
            screenWidth = 720,
            screenHeight = 1280,
            density = com.android.resources.Density.XHIGH
        )
    )

    private fun app(ctx: android.content.Context): AppState = AppState(Api(ctx)).apply {
        signedIn = true
        name = "محمد"
        balance = 120
        rooms = emptyList()
    }

    @Test
    fun homeSmall() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { HomeScreen(a) }
    }
}
