package com.focuslock.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MoonTest {
    @Test fun crescentLeavesTheUnlitSideTransparent() {
        val zone = ZoneId.of("Asia/Seoul")
        val sites = RuntimeEnvironment.getApplication().resources.openRawResource(R.raw.sky_zones)
            .bufferedReader().use { SkyClock.sites(it) }
        val at = LocalDateTime.of(2026, 12, 13, 22, 0).atZone(zone).toInstant()
        val sky = SkyClock.at(at, zone, sites)
        assertTrue(!sky.day && sky.phase in 0.1f..0.2f)
        val frame = LandscapeFrame(392f, 328f, 400f, sky)
        val image = Bitmap.createBitmap(392, 806, Bitmap.Config.ARGB_8888)
        fun pixel(x: Float) = image.getPixel((frame.body.x + x * frame.unit).roundToInt(), frame.body.y.roundToInt())
        for (dark in listOf(false, true)) for (soft in listOf(0f, 1f)) {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr,
                Canvas(android.graphics.Canvas(image)), Size(392f, 806f)) {
                FocusLandscape(dark).paint(this, 328f, 400f, soft, sky)
            }
            // Compare two star-free points on the same horizontal line of the sky gradient.
            val outside = pixel(-30f)
            val shadow = pixel(-10f)
            for (shift in listOf(0, 8, 16)) {
                assertEquals((outside shr shift and 255).toDouble(), (shadow shr shift and 255).toDouble(), 2.0)
            }
            assertTrue(Color.red(pixel(19f)) > 245 && Color.green(pixel(19f)) > 245)
        }
    }
}
