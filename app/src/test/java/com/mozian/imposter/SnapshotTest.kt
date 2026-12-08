package com.mozian.imposter

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class SnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6)

    @Test
    fun splash() {
        paparazzi.snapshot { com.mozian.imposter.ui.ImposterTheme { com.mozian.imposter.ui.SplashPreview() } }
    }
}
