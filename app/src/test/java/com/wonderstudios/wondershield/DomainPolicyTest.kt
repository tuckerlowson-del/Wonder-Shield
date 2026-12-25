package com.wonderstudios.wondershield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainPolicyTest {
    @Test fun emptyLocalListDoesNotBlockOrdinaryHost() {
        assertFalse(DomainPolicy.isBlocked("example.com"))
    }

    @Test fun acceptsNormalAndInternationalDomainNames() {
        assertTrue(DomainPolicy.isValidDomain("example.com"))
        assertTrue(DomainPolicy.isValidDomain("sub.example.co.za"))
        assertTrue(DomainPolicy.isValidDomain("bücher.de"))
    }

    @Test fun rejectsMalformedOrUrlLikeEntries() {
        assertFalse(DomainPolicy.isValidDomain("localhost"))
        assertFalse(DomainPolicy.isValidDomain("https://example.com"))
        assertFalse(DomainPolicy.isValidDomain("bad..example.com"))
        assertFalse(DomainPolicy.isValidDomain("-bad.example.com"))
        assertFalse(DomainPolicy.isValidDomain("example.com/path"))
        assertFalse(DomainPolicy.isValidDomain("example .com"))
    }
}
