package com.exmore.app.appcore

import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.exmore.app.MainActivity
import com.exmore.app.BuildConfig
import com.exmore.app.v11.*
import com.exmore.app.backup.*
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real installed app UI. The update dialog is an explicitly labelled visual fixture, not a published policy. */
@RunWith(AndroidJUnit4::class)
class ExMoreVisualDeviceTest {
    @Test fun encryptedLocalBackupRestoresStableRecordsAndRejectsDamage() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val runtime=V11Runtime(context);val original=runtime.start()
        val password="Android-Offline-Recovery-2026".toCharArray()
        val backup=Neo4LocalBackup(context);val sections=BackupSection.entries.toSet()
        fun encrypted()=ByteArrayOutputStream().also {backup.exportEncrypted(V11Storage(context).load(),it,sections,password)}.toByteArray()
        val baseline=encrypted()
        try {
            val fixture=TaskV11("android-backup-fixture","Offline backup fixture",date="2026-11-30")
            runtime.save(original.copy(tasks=original.tasks+fixture))
            val snapshot=encrypted()
            runtime.save(original)
            assertTrue(runCatching {backup.preview(snapshot.inputStream(),"incorrect-recovery-passphrase".toCharArray())}.isFailure)
            val damaged=snapshot.clone().also {it[it.lastIndex]=(it.last().toInt() xor 1).toByte()}
            assertTrue(runCatching {backup.preview(damaged.inputStream(),password)}.isFailure)
            assertEquals(original,V11Storage(context).load())
            val prepared=Neo4LocalBackup(context).preview(snapshot.inputStream(),password)
            val restored=backup.restore(prepared,prepared.token,sections,RestoreMode.REPLACE).database
            assertEquals(original.tasks+fixture,restored.tasks)
            assertEquals(restored,V11Storage(context).load())
        } finally {
            val prepared=backup.preview(baseline.inputStream(),password)
            backup.restore(prepared,prepared.token,sections,RestoreMode.REPLACE)
            password.fill('\u0000');baseline.fill(0)
        }
    }
    @Test fun calendarAndUpdateWindowInEnglishArabicDarkAndAmoled() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val device=UiDevice.getInstance(instrumentation)
        val store=NeoAppearanceStore(context);val original=store.load()
        fun shell(command: String)=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {it.readText()}
        fun capture(name: String) {
            shell("mkdir -p /sdcard/Download/exmore-visual-qa")
            val path="/sdcard/Download/exmore-visual-qa/$name.png"
            shell("screencap -p $path")
            assertTrue((shell("stat -c %s $path").trim().toLongOrNull()?:0)>0)
        }
        try {
            for((name,appearance) in listOf(
                "en-light" to original.copy(language=NeoLanguage.ENGLISH,uiDirection=NeoDirection.LTR,brightness=NeoBrightness.LIGHT),
                "ar-dark" to original.copy(language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,brightness=NeoBrightness.DARK),
                "ar-amoled" to original.copy(language=NeoLanguage.ARABIC,uiDirection=NeoDirection.RTL,brightness=NeoBrightness.AMOLED))) {
                store.save(appearance)
                val activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
                try {
                    val ar=appearance.language==NeoLanguage.ARABIC
                    // First launch may request permission. Dismiss without enabling live notifications.
                    val later = device.wait(Until.findObject(By.text(if (ar) "ليس الآن" else "Not now")), 15000)
                    later?.click()
                    assertTrue(device.wait(Until.hasObject(By.text(if(ar) "التقويم" else "Calendar")),20000))
                    capture("$name-calendar")
                    val settings = device.wait(Until.findObject(By.text(if(ar) "الإعدادات" else "Settings")),5000)
                    assertNotNull("Settings route",settings)
                    settings.click()
                    // Compose can merge a row's title and summary into one accessibility node.
                    // Target the actual settings scroll container and row, not arbitrary exact text.
                    assertTrue("Settings home did not open ($name)",
                        device.wait(Until.hasObject(By.res("exmore_settings_root")),10000))
                    val aboutTag = "exmore_settings_group_ABOUT"
                    val scroll = androidx.test.uiautomator.UiScrollable(
                        androidx.test.uiautomator.UiSelector().resourceId("exmore_settings_root").scrollable(true))
                    if (!device.hasObject(By.res(aboutTag))) {
                        scroll.setMaxSearchSwipes(20)
                        assertTrue("About row is not reachable by scrolling ($name)",
                            scroll.scrollIntoView(androidx.test.uiautomator.UiSelector().resourceId(aboutTag)))
                    }
                    val about = device.wait(Until.findObject(By.res(aboutTag)),5000)
                    assertNotNull("About row ($name)",about)
                    about.click()
                    assertTrue(device.wait(Until.hasObject(By.desc("ExMore")),5000))
                    capture("$name-about-top")
                    if (!device.hasObject(By.desc("K.A"))) {
                        val aboutScroll = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true))
                        assertTrue(aboutScroll.scrollIntoView(androidx.test.uiautomator.UiSelector().description("K.A")))
                    }
                    assertTrue(device.wait(Until.hasObject(By.desc("K.A")),5000))
                    capture("$name-about-developer")
                    device.pressBack()
                    val calendar = device.wait(Until.findObject(By.text(if(ar) "التقويم" else "Calendar")),5000)
                    assertNotNull("Calendar route",calendar)
                    calendar.click()
                    val title=if(ar) "معاينة اختبار التحديث" else "Update UI test preview"
                    val release=AppCorePolicyV2.Release(BuildConfig.VERSION_CODE+1,"visual-test-only",
                        "https://github.com/drkarimelshenawy/todo-shift-android/releases/download/visual-test/fixture.apk",1024L*1024,
                        "a".repeat(64),"b".repeat(64),title,"","",false)
                    instrumentation.runOnMainSync {AppCoreUpdateDialog.show(activity,release)}
                    assertTrue(device.wait(Until.hasObject(By.text(title)),5000))
                    capture("$name-update-preview")
                    device.pressBack()
                } catch (failure: Throwable) {
                    runCatching { capture("$name-failure") }
                    runCatching { shell("uiautomator dump /sdcard/Download/exmore-visual-qa/$name-failure.xml") }
                    throw failure
                } finally {instrumentation.runOnMainSync {activity.finish()};instrumentation.waitForIdleSync()}
            }
        } finally {store.save(original)}
    }
}
