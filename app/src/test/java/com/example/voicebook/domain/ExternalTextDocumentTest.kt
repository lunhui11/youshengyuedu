package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test

class ExternalTextDocumentTest {
    @Test fun acceptsTxtWithKnownOrGenericMime() {
        assertTrue(ExternalTextDocument.supports("content","小说.TXT","application/octet-stream"))
        assertTrue(ExternalTextDocument.supports("file","novel.txt",null))
        assertTrue(ExternalTextDocument.supports("content",null,"text/plain"))
    }
    @Test fun rejectsNonLocalSourcesAndSpoofedBinaryNames() {
        assertFalse(ExternalTextDocument.supports("https","book.txt","text/plain"))
        assertFalse(ExternalTextDocument.supports("content","app.apk","text/plain"))
        assertFalse(ExternalTextDocument.supports("content","book.pdf","text/plain"))
        assertFalse(ExternalTextDocument.supports("content",null,"application/octet-stream"))
    }
}
