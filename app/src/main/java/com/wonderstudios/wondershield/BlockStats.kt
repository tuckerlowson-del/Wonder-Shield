package com.wonderstudios.wondershield

import android.content.Context

object BlockStats {
    private const val PREFS = "wonder_shield_block_stats"
    private const val SITE_HOSTS = "site_hosts"
    private const val AD_HOSTS = "ad_hosts"
    private const val SITE_EVENTS = "site_events"
    private const val AD_EVENTS = "ad_events"
    private const val OTHER_EVENTS = "other_events"

    data class Snapshot(
        val sitesBlocked: Int,
        val adsBlocked: Int,
        val otherRequestsBlocked: Int,
        val totalBlocked: Int
    )

    @Synchronized fun recordSite(context: Context, host: String) = record(context, SITE_HOSTS, SITE_EVENTS, host)
    @Synchronized fun recordAd(context: Context, host: String) = record(context, AD_HOSTS, AD_EVENTS, host)
    @Synchronized fun recordOther(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putLong(OTHER_EVENTS, p.getLong(OTHER_EVENTS, 0L) + 1L).apply()
    }

    private fun record(context: Context, setKey: String, eventKey: String, host: String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hosts = p.getStringSet(setKey, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (host.isNotBlank()) hosts.add(host.lowercase())
        p.edit().putStringSet(setKey, hosts).putLong(eventKey, p.getLong(eventKey, 0L) + 1L).apply()
    }

    fun snapshot(context: Context): Snapshot {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sites = p.getStringSet(SITE_HOSTS, emptySet())?.size ?: 0
        val ads = p.getStringSet(AD_HOSTS, emptySet())?.size ?: 0
        val other = p.getLong(OTHER_EVENTS, 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val siteEvents = p.getLong(SITE_EVENTS, 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val adEvents = p.getLong(AD_EVENTS, 0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return Snapshot(sites, ads, other, siteEvents + adEvents + other)
    }
}
