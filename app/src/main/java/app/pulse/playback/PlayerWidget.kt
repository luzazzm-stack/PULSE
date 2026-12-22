package app.pulse.playback

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.widget.RemoteViews
import app.pulse.MainActivity
import app.pulse.R
import app.pulse.core.StreamItem
import app.pulse.core.sharpCover
import coil.imageLoader
import coil.request.ImageRequest
import coil.transform.RoundedCornersTransformation

/** Home screen widget: the current song with previous, play and next. */
class PlayerWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val queue = PlayQueue.get(context.applicationContext as Application)
        when (intent.action) {
            TOGGLE -> queue.outside { togglePlay() }
            NEXT -> queue.outside { next() }
            PREV -> queue.outside { prev() }
        }
    }

    // Placed on the screen, or the launcher restarted: draw what is known now.
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val ui = PlayQueue.get(context.applicationContext as Application).ui.value
        manager.updateAppWidget(ids, views(context, ui.current, ui.isPlaying, null))
        PlayQueue.get(context.applicationContext as Application).redrawWidget()
    }

    companion object {
        private const val TOGGLE = "app.pulse.widget.TOGGLE"
        private const val NEXT = "app.pulse.widget.NEXT"
        private const val PREV = "app.pulse.widget.PREV"

        suspend fun show(app: Application, track: StreamItem?, playing: Boolean) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(app, PlayerWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            manager.updateAppWidget(ids, views(app, track, playing, null))
            val art = track?.thumbnailUrl ?: return
            val r = app.imageLoader.execute(
                ImageRequest.Builder(app).data(sharpCover(art, 240)).size(240).allowHardware(false).transformations(RoundedCornersTransformation(28f)).build(),
            )
            (r.drawable as? BitmapDrawable)?.bitmap?.let { manager.updateAppWidget(ids, views(app, track, playing, it)) }
        }

        private fun views(context: Context, track: StreamItem?, playing: Boolean, art: Bitmap?): RemoteViews {
            fun send(action: String) = PendingIntent.getBroadcast(
                context, 0, Intent(context, PlayerWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.title, track?.title ?: context.getString(R.string.app_name))
                setTextViewText(R.id.artist, track?.uploader ?: "Tap to pick a song")
                if (art != null) setImageViewBitmap(R.id.cover, art) else if (track == null) setImageViewResource(R.id.cover, R.mipmap.ic_launcher)
                setImageViewResource(R.id.play, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
                setContentDescription(R.id.play, if (playing) "Pause" else "Play")
                setOnClickPendingIntent(R.id.root, open)
                // Without a queue the buttons have nothing to do: they open the app too.
                setOnClickPendingIntent(R.id.play, if (track == null) open else send(TOGGLE))
                setOnClickPendingIntent(R.id.next, if (track == null) open else send(NEXT))
                setOnClickPendingIntent(R.id.prev, if (track == null) open else send(PREV))
            }
        }
    }
}
