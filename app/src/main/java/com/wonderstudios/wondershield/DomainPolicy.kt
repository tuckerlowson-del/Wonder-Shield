package com.wonderstudios.wondershield

import android.content.Context
import java.util.Locale

object DomainPolicy {
    private const val PREFS = "wonder_shield_personal_blocklist"
    private const val PERSONAL = "domains"
    @Volatile private var loaded = false
    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var adBlocked: Set<String> = emptySet()
    @Volatile private var personalBlocked: Set<String> = emptySet()

    @Synchronized fun load(context: Context) {
        if (loaded) return
        blocked = loadList(context, "blocked-domains.txt")
        adBlocked = loadList(context, "ad-domains.txt")
        personalBlocked = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(PERSONAL, emptySet())?.toSet() ?: emptySet()
        loaded = true
    }

    @Synchronized fun addPersonalDomain(context: Context, raw: String): Boolean {
        load(context)
        val domain = normalize(raw)
        if (domain.isBlank() || !domain.contains('.') || domain.contains(' ') ||
            domain.startsWith('.') || domain.endsWith('.') ||
            !domain.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return false
        val updated = personalBlocked.toMutableSet().apply { add(domain) }
        personalBlocked = updated
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(PERSONAL, updated).apply()
        return true
    }

    fun personalDomains(): Set<String> = personalBlocked.toSet()

    private fun loadList(context: Context, file: String): Set<String> = runCatching {
        context.assets.open(file).bufferedReader().useLines { lines ->
            lines.map { normalize(it.substringBefore("#")) }
                .filter { it.isNotBlank() && it.contains('.') && !it.contains(' ') }.toSet()
        }
    }.getOrDefault(emptySet())

    private fun normalize(host: String) = host.trim().trimEnd('.').lowercase(Locale.ROOT)

    private fun matches(host: String, domains: Set<String>): Boolean {
        var value = normalize(host)
        if (value.isBlank()) return false
        while (value.isNotEmpty()) {
            if (domains.contains(value)) return true
            val dot = value.indexOf('.')
            if (dot < 0) break
            value = value.substring(dot + 1)
        }
        return false
    }

    fun isBlocked(host: String): Boolean = matches(host, blocked) || matches(host, personalBlocked)
    fun isAdHost(host: String): Boolean = matches(host, adBlocked)
}
