package com.exmore.app.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.exmore.app.R
import kotlin.math.roundToInt

/** The OS tints the status icon; the notification card can also show the full launcher art. */
internal fun NotificationCompat.Builder.withExMoreArtwork(context: Context): NotificationCompat.Builder {
    setSmallIcon(R.drawable.exmore_notification_small)
    // Use the actual launcher resource, not a different monogram. Limit Binder payload and
    // fall back to the correct small icon even if the OEM drawable cannot be rasterized.
    val icon = runCatching {
        val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher) ?: return@runCatching null
        val side = (64 * context.resources.displayMetrics.density).roundToInt().coerceIn(64, 192)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, side, side)
        drawable.draw(Canvas(bitmap))
        bitmap
    }.getOrNull()
    if (icon != null) setLargeIcon(icon)
    return this
}
