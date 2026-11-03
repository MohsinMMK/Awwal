package com.universal.messenger.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.R
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T4-F3: Glance composables are not Compose UI, so the live widget cannot be captured with the
 * Compose test rule. This renders the static picker preview (`widget_conversations_preview.xml`,
 * the same RemoteViews-safe layout the launcher inflates) and the text-only error layout through
 * `LayoutInflater` for visual review in `build/outputs/renders/`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetPreviewScreenshotTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val outputDir = File(System.getProperty("awwal.renderDir") ?: "build/outputs/renders").apply { mkdirs() }

    private fun render(layout: Int, name: String, widthDp: Int = 250, heightDp: Int = 250) {
        val density = context.resources.displayMetrics.density
        val view = LayoutInflater.from(context).inflate(layout, null, false)
        val width = (widthDp * density).toInt()
        val height = (heightDp * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        val bitmap = createBitmap(width, height)
        view.draw(Canvas(bitmap))
        val file = File(outputDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    @Test
    @Config(sdk = [36], qualifiers = "xxhdpi")
    fun widgetPreviewLight() {
        render(R.layout.widget_conversations_preview, "widget_preview_light")
        render(R.layout.widget_error, "widget_error_light", heightDp = 110)
    }

    @Test
    @Config(sdk = [36], qualifiers = "night-xxhdpi")
    fun widgetPreviewDark() {
        render(R.layout.widget_conversations_preview, "widget_preview_dark")
        render(R.layout.widget_error, "widget_error_dark", heightDp = 110)
    }
}
