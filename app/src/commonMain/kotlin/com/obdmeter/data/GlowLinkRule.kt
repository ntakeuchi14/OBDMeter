package com.obdmeter.data

import com.obdmeter.DisplayLight

/** ライト連動の判定 (画面は使わない) */
object GlowLinkRule {
    /** ライトが点いているか。連動しない設定・読めないときは null */
    fun lightOn(l: DisplayLight, s: AppSettings, carLight: Double? = null, now: Long = com.obdmeter.util.nowMs()): Boolean? = when (s.glowLink) {
        GlowLink.CAR_LIGHT -> carLight?.let { it >= 0.5 }
        GlowLink.TIME -> inNightTime(s, now)
        GlowLink.TIME_CAR_LIGHT -> inNightTime(s, now) || (carLight?.let { it >= 0.5 } ?: false)
        GlowLink.OFF -> null
        GlowLink.NIGHT_MODE -> l.nightMode
        GlowLink.BRIGHTNESS -> l.brightness?.let { it <= s.glowLinkBrightness }
        GlowLink.SYSTEM_VALUE -> if (s.glowLinkKey.isEmpty()) null else l.custom?.let { it == s.glowLinkValue }
    }

    /** "HH:MM" → その日の 0 時からの分 (読めなければ null) */
    fun parseTime(t: String): Int? {
        val p = t.trim().split(':')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /** 今がライト ON の時刻の間か (ON の時刻 〜 OFF の時刻。日をまたいでもよい) */
    fun inNightTime(s: AppSettings, now: Long): Boolean {
        val on = parseTime(s.glowLinkOnTime) ?: return false
        val off = parseTime(s.glowLinkOffTime) ?: return false
        val t = (com.obdmeter.core.DeviceItems.jstSecondsOfDay(now) / 60).toInt()
        return when {
            on == off -> false
            on < off -> t in on until off
            else -> t >= on || t < off
        }
    }
}
