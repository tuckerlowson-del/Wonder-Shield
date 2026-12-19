package com.wonderstudios.wondershield

import org.junit.Assert.assertFalse
import org.junit.Test

class DomainPolicyTest {
    @Test fun emptyLocalListDoesNotBlockOrdinaryHost() {
        assertFalse(DomainPolicy.isBlocked("example.com"))
    }
}
