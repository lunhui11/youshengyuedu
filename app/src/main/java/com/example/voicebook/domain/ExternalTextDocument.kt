package com.example.voicebook.domain

import java.util.Locale

/** External intents are untrusted; a broad system MIME match is not permission to import binaries. */
object ExternalTextDocument {
    fun supports(scheme: String?, name: String?, mime: String?): Boolean {
        if (scheme !in setOf("content", "file")) return false
        val filename=name?.substringAfterLast('/')?.trim().orEmpty()
        if(filename.contains('.')) return filename.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("txt","text")
        return mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) in setOf("text/plain","text/x-txt","application/txt","application/x-txt")
    }
}
