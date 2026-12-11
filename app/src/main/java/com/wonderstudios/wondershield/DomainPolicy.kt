package com.wonderstudios.wondershield

import android.content.Context
import java.util.Locale

object DomainPolicy {
    @Volatile private var loaded = false
    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var adBlocked: Set<String> = emptySet()

    @Synchronized fun load(context: Context) {
        if (loaded) return
        blocked = loadList(context, "blocked-domains.txt")
        adBlocked = loadList(context, "ad-domains.txt")
        loaded = true
    }

    private fun loadList(context: Context, file: String): Set<String> = runCatching {
        context.assets.open(file).bufferedReader().useLines { lines ->
            lines.map { it.substringBefore("#").trim().lowercase(Locale.ROOT).trim('.') }
                .filter { it.isNotBlank() && it.contains('.') && !it.contains(' ') }.toSet()
        }
    }.getOrDefault(emptySet())

    private fun matches(host: String, domains: Set<String>): Boolean {
        var value = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (value.isBlank()) return false
        while (value.isNotEmpty()) {
            if (domains.contains(value)) return true
            val dot = value.indexOf('.')
            if (dot < 0) break
            value = value.substring(dot + 1)
        }
        return false
    }

    fun isBlocked(host: String): Boolean = matches(host, blocked)
    fun isAdHost(host: String): Boolean = matches(host, adBlocked)
}
