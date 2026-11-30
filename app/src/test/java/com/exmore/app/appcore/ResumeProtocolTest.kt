package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test

class ResumeProtocolTest {
    @Test fun acceptsOnlyStrongSafeETags() {
        assertTrue(ResumeProtocol.strongETag("\"release-v1\""))
        for(value in listOf(null,"W/\"v1\"","v1","\"v1\r\nRange: bytes=0-\"","\"a\"b\""))
            assertFalse(ResumeProtocol.strongETag(value))
    }
    @Test fun validatesExactOffsetAndWholeObjectIdentity() {
        assertTrue(ResumeProtocol.validRange("bytes 100-999/1000",100,1000,900))
        assertTrue(ResumeProtocol.validRange("bytes 100-999/1000",100,1000,-1))
        for(header in listOf("bytes 0-999/1000","bytes 100-999/1001","bytes 100-1000/1000","bytes */1000","bytes 999-100/1000"))
            assertFalse(ResumeProtocol.validRange(header,100,1000,900))
        assertFalse(ResumeProtocol.validRange("bytes 100-999/1000",100,1000,899))
    }
}
