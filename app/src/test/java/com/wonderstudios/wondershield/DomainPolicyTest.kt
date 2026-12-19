package com.wonderstudios.wondershield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainPolicyTest {
    @Test fun emptyLocalListDoesNotBlockOrdinaryHost() {
        assertFalse(DomainPolicy.isBlocked("example.com"))
    }

    @Test fun adMatchingIncludesSubdomainsWhenListIsLoaded() {
        // The asset list is loaded by the Android application before use.
        assertTrue(DomainPolicy.isAdHost("pagead2.googlesyndication.com"))
    }
}
