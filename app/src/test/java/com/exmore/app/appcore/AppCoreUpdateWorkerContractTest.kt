package com.exmore.app.appcore

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.work.NetworkType

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AppCoreUpdateWorkerContractTest {
    private fun release() = AppCorePolicyV2.Release(102,"4.4.6",
        "https://github.com/drkarimelshenawy/todo-shift-android/releases/download/v4.4.6/ExMore.apk",
        24000000,"a".repeat(64),"b".repeat(64),"Title","Message","Notes",false)

    @Test fun persistedRequestRetainsReleaseIdentityAndNetworkConstraint() {
        val r = release()
        val reconstructed = AppCoreUpdateWorker.decode(AppCoreUpdateWorker.encode(r))
        assertEquals(r,reconstructed)
        val request = AppCoreUpdateWorker.request(r)
        assertTrue(AppCoreUpdateWorker.tag(r) in request.tags)
        assertEquals(NetworkType.CONNECTED,request.workSpec.constraints.requiredNetworkType)
        assertNotEquals(request.id,AppCoreUpdateWorker.request(r).id)
    }

    @Test fun staleReleaseCannotPassWorkerIdentityCheck() {
        val r=release()
        for(other in listOf(r.copy(code=103),r.copy(url=r.url+"-changed"),r.copy(bytes=12),
            r.copy(sha256="c".repeat(64)),r.copy(signerSha256="d".repeat(64)))) {
            assertFalse(AppCoreUpdateWorker.same(r,other))
        }
        assertTrue(AppCoreUpdateWorker.same(r,r.copy(notes="Presentation is not identity")))
    }

    @Test fun presentationCannotExceedWorkManagerDataLimit() {
        val r=release().copy(title="ت".repeat(5000),message="ت".repeat(5000),notes="🚙".repeat(5000))
        val recreated=AppCoreUpdateWorker.decode(AppCoreUpdateWorker.encode(r))
        assertTrue(AppCoreUpdateWorker.same(r,recreated))
        assertTrue(recreated.notes.length <= 1000)
    }
}
