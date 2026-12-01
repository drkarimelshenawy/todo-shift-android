package com.exmore.app.cloud

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.exmore.app.backup.*
import com.exmore.app.v11.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PortableSyncTest {
    private class Device(base: Context,private val id: String): ContextWrapper(base) {
        override fun getApplicationContext(): Context=this
        override fun getSharedPreferences(name: String,mode: Int): SharedPreferences=baseContext.getSharedPreferences("$id-$name",mode)
        override fun getFilesDir(): File=File(baseContext.filesDir,id).apply { mkdirs() }
        override fun getNoBackupFilesDir(): File=File(filesDir,"private").apply { mkdirs() }
        override fun getCacheDir(): File=File(filesDir,"cache").apply { mkdirs() }
    }
    private class MemoryDrive: SyncTransport {
        var failUploads=false
        val data=linkedMapOf<String,ByteArray>()
        private val entries=linkedMapOf<String,DriveFiles.Entry>()
        override fun listSync()=entries.values.toList()
        override fun uploadSync(file: File): String {
            check(!failUploads) {"Simulated transport failure"}
            val id=java.util.UUID.randomUUID().toString();val bytes=file.readBytes();data[id]=bytes
            entries[id]=DriveFiles.Entry(id,file.name,bytes.size.toLong(),java.time.Instant.now().toString(),Neo4BackupFormat.sha256(bytes));return id
        }
        override fun download(entry: DriveFiles.Entry,target: File) { target.writeBytes(data.getValue(entry.id)) }
        override fun delete(entry: DriveFiles.Entry) { data.remove(entry.id);entries.remove(entry.id) }
    }
    private fun device(id: String)=Device(RuntimeEnvironment.getApplication(),id).also {
        V11Runtime(it).start()
        it.getSharedPreferences("exmore_google_profile",0).edit().putString("email","fixture@example.test").commit()
    }
    private fun synchronize(c: Context,drive: MemoryDrive,password: CharArray) {
        val engine=PortableSync(c);val plan=engine.prepare(drive,password)
        assertTrue("Unexpected conflicts: ${plan.conflicts}",plan.conflicts.isEmpty())
        assertTrue(engine.apply(drive,plan,password,false).uploaded)
    }
    @Test fun twoIsolatedStoresMergeAndDoNotResurrectDeletion() {
        val a=device("a");val b=device("b");val password="fixture-Recovery-2026".toCharArray()
        val archive=java.io.ByteArrayOutputStream().also { Neo4LocalBackup(a).export(V11Storage(a).load(),it) }
        val backupB=Neo4LocalBackup(b);val prepared=backupB.preview(archive.toByteArray().inputStream());backupB.restore(prepared,prepared.token)
        val drive=MemoryDrive()
        synchronize(a,drive,password);synchronize(b,drive,password)
        val original=V11Storage(a).load()
        V11Storage(a).save(original.copy(tasks=listOf(TaskV11("shared-task","Task",date="2026-11-30"))))
        synchronize(a,drive,password);synchronize(b,drive,password)
        assertEquals(listOf("shared-task"),V11Storage(b).load().tasks.map { it.id })
        val oldB=V11Storage(b).load();V11Storage(b).save(oldB.copy(tasks=emptyList()))
        synchronize(b,drive,password);synchronize(a,drive,password)
        assertTrue(V11Storage(a).load().tasks.isEmpty())
        assertTrue(drive.data.size<=2)
    }
    @Test fun twoPreparedPlansCannotCommitAgainstSameBaseline() {
        val c=device("competing-plan");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val first=PortableSync(c);val second=PortableSync(c)
        val a=first.prepare(drive,password);val b=second.prepare(drive,password)
        assertTrue(first.apply(drive,a,password,false).uploaded)
        val before=drive.data.keys.toSet()
        assertTrue(runCatching { second.apply(drive,b,password,false) }.isFailure)
        assertEquals(before,drive.data.keys.toSet())
    }
    @Test fun sameEmailNewSessionInvalidatesOldAuthorization() {
        val c=device("account-session");val store=GoogleAccountStore(c)
        val previous=store.session()
        c.getSharedPreferences("exmore_google_profile",0).edit().putString("session","next-session").commit()
        assertNotEquals(previous,store.session())
        assertEquals("next-session",store.session())
        c.getSharedPreferences("exmore_google_profile",0).edit().clear().commit()
        assertNull(store.session())
    }
    @Test fun localChangesAfterPlanningPreventAnyOverwrite() {
        val c=device("stale");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val engine=PortableSync(c);val plan=engine.prepare(drive,password)
        val next=V11Storage(c).load().copy(tasks=listOf(TaskV11("new-draft","Keep",date="2026-11-30")))
        V11Storage(c).save(next)
        assertTrue(runCatching { engine.apply(drive,plan,password,false) }.isFailure)
        assertEquals(next,V11Storage(c).load());assertTrue(drive.data.isEmpty())
    }
    @Test fun aFailedUploadIsRetriedEvenWhenTheLocalMergeHasAlreadyBeenPersisted() {
        val c=device("upload-retry");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val next=V11Storage(c).load().copy(tasks=listOf(TaskV11("retry-task","Keep until uploaded",date="2026-11-30")))
        V11Storage(c).save(next)
        val engine=PortableSync(c)
        drive.failUploads=true
        assertFalse(engine.apply(drive,engine.prepare(drive,password),password,false).uploaded)
        assertTrue(drive.data.isEmpty());assertEquals(0L,engine.lastSuccess())
        drive.failUploads=false
        val retry=engine.prepare(drive,password)
        assertTrue(retry.uploadNeeded);assertFalse(retry.changed)
        val result=engine.apply(drive,retry,password,false)
        assertTrue(result.uploaded);assertNull(result.restored)
        assertEquals(next,V11Storage(c).load());assertEquals(1,drive.data.size)
        val recovered=EncryptedBackup.decrypt(drive.data.values.single(),password)
        assertTrue(String(recovered).contains("retry-task"))
    }
    @Test fun settingsChangesAfterPlanningAreAlsoProtected() {
        val c=device("settings");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val engine=PortableSync(c);val plan=engine.prepare(drive,password)
        val store=NeoAppearanceStore(c);val next=store.load().copy(cardOpacity=.8f);store.save(next)
        assertTrue(runCatching {engine.apply(drive,plan,password,false)}.isFailure)
        assertEquals(.8f,store.load().cardOpacity);assertTrue(drive.data.isEmpty())
    }
    @Test fun backgroundApplyDefersWhileAnEditorIsVisible() {
        val c=device("visible");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val engine=PortableSync(c);val plan=engine.prepare(drive,password);val before=V11Storage(c).load()
        SyncVisibility.setForeground(true)
        try {
            assertTrue(runCatching {engine.apply(drive,plan,password,false,requireBackground=true)}.isFailure)
            assertEquals(before,V11Storage(c).load());assertTrue(drive.data.isEmpty())
        } finally {SyncVisibility.setForeground(false)}
    }
    @Test fun aReplacedBackgroundRunCannotRestoreOrUpload() {
        val c=device("replaced-run");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val engine=PortableSync(c);val plan=engine.prepare(drive,password);val before=V11Storage(c).load()
        assertTrue(runCatching {engine.apply(drive,plan,password,false,mayContinue={false})}.isFailure)
        assertEquals(before,V11Storage(c).load());assertTrue(drive.data.isEmpty())
    }
    @Test fun backgroundBindingRejectsAccountAndRecoverySettingsReplacement() {
        val c=device("binding");val email="fixture@example.test"
        val p=c.getSharedPreferences("exmore_private_backup_schedule",0)
        p.edit().putBoolean("enabled",true).putString("account",email).putString("secret","ciphertext-a").commit()
        assertTrue(AutomaticDriveBackup.isCurrent(c,email,"ciphertext-a"))
        p.edit().putString("secret","ciphertext-b").commit()
        assertFalse(AutomaticDriveBackup.isCurrent(c,email,"ciphertext-a"))
        c.getSharedPreferences("exmore_google_profile",0).edit().putString("email","other@example.test").commit()
        p.edit().putString("account","other@example.test").commit()
        assertFalse(AutomaticDriveBackup.isCurrent(c,email,"ciphertext-b"))
    }
    @Test fun anOlderRestoreCannotSilentlyOverwriteNewerSyncedData() {
        val c=device("restore-review");val drive=MemoryDrive();val password="fixture-Recovery-2026".toCharArray()
        val backup=Neo4LocalBackup(c)
        val old=java.io.ByteArrayOutputStream().also {backup.export(V11Storage(c).load(),it)}.toByteArray()
        synchronize(c,drive,password)
        val db=V11Storage(c).load();V11Storage(c).save(db.copy(tasks=listOf(TaskV11("latest","Latest",date="2026-11-30"))))
        synchronize(c,drive,password)
        val prepared=backup.preview(old.inputStream());backup.restore(prepared,prepared.token)
        val engine=PortableSync(c);val review=engine.prepare(drive,password)
        assertTrue(review.conflicts.contains("restore-review"))
        assertTrue(runCatching {engine.apply(drive,review,password,false)}.isFailure)
        val selected=engine.prepare(drive,password,preferRemote=true)
        engine.apply(drive,selected,password,true)
        assertEquals(listOf("latest"),V11Storage(c).load().tasks.map {it.id})
    }
}
