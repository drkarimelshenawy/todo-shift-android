package com.exmore.app.appcore

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCoreRegistryScheduleTest {
    @Test fun initialRegistrationDoesNotWaitForDeviceUptime() {
        assertTrue(AppCoreRegistry.heartbeatDue(true, false, 0L, -3600000L, -3660000L))
    }

    @Test fun disabledRegistryOnlyRetriesPendingDeletion() {
        assertFalse(AppCoreRegistry.heartbeatDue(false, false, 9999999L, 0L, 0L))
        assertTrue(AppCoreRegistry.heartbeatDue(false, true, 300000L, 0L, 0L))
        assertFalse(AppCoreRegistry.heartbeatDue(false, true, 299999L, 0L, 0L))
    }

    @Test fun successfulHeartbeatRateLimitAndFailedAttemptBackoffAreIndependent() {
        assertFalse(AppCoreRegistry.heartbeatDue(true, false, 3659999L, 0L, 0L))
        assertTrue(AppCoreRegistry.heartbeatDue(true, false, 3660000L, 0L, 0L))
        assertFalse(AppCoreRegistry.heartbeatDue(true, false, 299999L, 0L, -3660000L))
        assertTrue(AppCoreRegistry.heartbeatDue(true, false, 300000L, 0L, -3660000L))
    }
}
