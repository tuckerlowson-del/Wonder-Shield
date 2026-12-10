package com.wonderstudios.wondershield

import android.content.Context
import java.util.Locale

object DomainPolicy {
    @Volatile private var loaded = false
    @Volatile private var blocked: Set<String> = emptySet()

    @Synchronized fun load(context: Context) {
        if (loaded) return
        blocked = runCatching {
            context.assets.open("blocked-domains.txt").bufferedReader().useLines { lines ->
                lines.map { it.substringBefore("#").trim().lowercase(Locale.ROOT).trim('.') }
                    .filter { it.isNotBlank() && it.contains('.') && !it.contains(' ') }.toSet()
            }
        }.getOrDefault(emptySet())
        loaded = true
    }

    fun isBlocked(host: String): Boolean {
        var value = host.trim().trimEnd('.').lowercase(Locale.ROOT)
        if (value.isBlank()) return false
        while (value.isNotEmpty()) {
            if (blocked.contains(value)) return true
            val dot = value.indexOf('.')
            if (dot < 0) break
            value = value.substring(dot + 1)
        }
        return false
    }
}
