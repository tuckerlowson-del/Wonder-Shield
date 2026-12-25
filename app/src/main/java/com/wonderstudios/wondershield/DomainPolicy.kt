package com.wonderstudios.wondershield

import android.content.Context
import java.net.IDN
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
        val domain = normalizeDomain(raw) ?: return false
        val updated = personalBlocked.toMutableSet().apply { add(domain) }
        personalBlocked = updated
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(PERSONAL, updated).apply()
        return true
    }

    @Synchronized fun removePersonalDomain(context: Context, raw: String): Boolean {
        load(context)
        val domain = normalizeDomain(raw) ?: return false
        val updated = personalBlocked.toMutableSet()
        if (!updated.remove(domain)) return false
        personalBlocked = updated
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(PERSONAL, updated).apply()
        return true
    }

    fun personalDomains(): Set<String> = personalBlocked.toSet()

    private fun loadList(context: Context, file: String): Set<String> = runCatching {
        context.assets.open(file).bufferedReader().useLines { lines ->
            lines.map { normalizeHost(it.substringBefore("#")) }
                .filter { it.isNotBlank() && it.contains('.') && !it.contains(' ') }.toSet()
        }
    }.getOrDefault(emptySet())

    private fun normalizeHost(host: String): String =
        host.trim().trimEnd('.').lowercase(Locale.ROOT)

    internal fun normalizeDomain(raw: String): String? {
        val candidate = raw.trim().trimEnd('.')
        if (candidate.isBlank() || candidate.contains("://") || candidate.any { it.isWhitespace() || it == '/' || it == ':' }) return null
        val ascii = runCatching { IDN.toASCII(candidate, IDN.USE_STD3_ASCII_RULES) }.getOrNull() ?: return null
        val domain = ascii.lowercase(Locale.ROOT)
        if (domain.length > 253 || !domain.contains('.')) return null
        val labels = domain.split('.')
        if (labels.size < 2 || labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    !label.first().isLetterOrDigit() || !label.last().isLetterOrDigit() ||
                    label.any { !(it.isLetterOrDigit() || it == '-') }
            }) return null
        return domain
    }

    internal fun isValidDomain(raw: String): Boolean = normalizeDomain(raw) != null

    private fun matches(host: String, domains: Set<String>): Boolean {
        var value = normalizeHost(host)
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
