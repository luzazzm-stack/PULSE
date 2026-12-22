package app.pulse

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The video as a small window over other apps (Android calls it picture-in-picture). */
object Floating {
    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()
    /** A video is on screen and playing: leaving the app then shrinks it instead of hiding it. */
    private var wanted = false

    fun possible(a: Activity) = Build.VERSION.SDK_INT >= 26 && a.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun want(a: Activity, on: Boolean) {
        if (on == wanted) return
        wanted = on
        // From Android 12 the system starts it itself, smoothly, on the way to the home screen.
        if (Build.VERSION.SDK_INT >= 31 && possible(a)) runCatching { a.setPictureInPictureParams(params()) }
    }

    fun start(a: Activity) {
        if (Build.VERSION.SDK_INT >= 26 && possible(a)) runCatching { a.enterPictureInPictureMode(params()) }.onFailure { Log.w("PULSE", "no floating window", it) }
    }

    fun leaving(a: Activity) { if (wanted && Build.VERSION.SDK_INT in 26..30) start(a) }
    fun changed(on: Boolean) { _active.value = on }

    @androidx.annotation.RequiresApi(26)
    private fun params() = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(wanted) }.build()
}
