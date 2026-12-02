package com.vitube.app.data

import android.content.Context
import com.vitube.app.ViTubeApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/**
 * Kids profile rules: counts today's watch time and says when the daily limit is reached.
 * A parent can unlock the rest of the day with the PIN.
 */
object KidsGuard {
    private val prefs get() = ViTubeApp.instance.getSharedPreferences("kids", Context.MODE_PRIVATE)
    private val _timeUp = MutableStateFlow(false)
    /** True while a kids profile has used up today's time. */
    val timeUp: StateFlow<Boolean> = _timeUp

    private fun today() = LocalDate.now().toString()
    private fun key(id: String) = "used-$id-${today()}"

    /** Seconds watched today by profile [id]. */
    fun usedSeconds(id: String) = prefs.getLong(key(id), 0L)

    /** Called every few seconds while a video plays. Returns true when the limit has just been reached. */
    fun tick(seconds: Long): Boolean {
        val lib = ViTubeApp.instance.library
        val p = lib.activeProfileInfo
        if (p == null || !p.kids) { _timeUp.value = false; return false }
        val used = usedSeconds(p.id) + seconds
        prefs.edit().putLong(key(p.id), used).apply()
        return check()
    }

    /** Updates [timeUp] for the active profile (e.g. after switching profiles). */
    fun check(): Boolean {
        val p = ViTubeApp.instance.library.activeProfileInfo
        val up = p != null && p.kids && p.dailyLimitMin > 0 && !unlockedToday(p.id) && usedSeconds(p.id) >= p.dailyLimitMin * 60L
        _timeUp.value = up
        return up
    }

    fun unlockedToday(id: String) = prefs.getString("unlocked-$id", "") == today()

    /** Parent entered the PIN: no limit for the rest of today. */
    fun unlockToday(id: String) {
        prefs.edit().putString("unlocked-$id", today()).apply()
        _timeUp.value = false
    }

    fun pinOk(pin: String) = ViTubeApp.instance.library.activeProfileInfo?.let { !it.kids || it.pin == pin } ?: true
}
