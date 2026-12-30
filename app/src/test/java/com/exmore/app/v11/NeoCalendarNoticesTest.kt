package com.exmore.app.v11

import org.junit.Assert.*
import org.junit.Test

class NeoCalendarNoticesTest {
    private val date = "2026-11-29"
    private val linked = DayItemV11("linked",date,"cal",DayItemTypeV11.NOTE,"Rich","**Original**",createdAt=10L)
    private val independent = linked.copy(id="independent",noteCalendarLinked=false)
    private val base = V11Database(calendars=listOf(AppCalendarV11("cal","Work","#123456")),
        dayItems=listOf(linked,independent),days=listOf(DayEntryV11("day",date,"cal",note="Legacy day\nAll text")))

    @Test fun legacyDayFieldMigratesExactlyOnceAndExistingNotesAreUnchanged() {
        val next = NeoCalendarNotices.migrateLegacyDays(base)
        val notice = next.dayItems.single { it.type == DayItemTypeV11.NOTICE }
        assertEquals("Legacy day\nAll text",notice.details)
        assertEquals(date, notice.date)
        assertEquals("cal",notice.calendarId)
        assertEquals("",next.days.single().note)
        assertEquals(listOf(linked,independent),next.dayItems.filter { it.type == DayItemTypeV11.NOTE })
        assertEquals(next,NeoCalendarNotices.migrateLegacyDays(next))
        assertEquals(next,NeoCalendarNotices.migrateLegacyDays(base))
    }

    @Test fun noticesCanBeAddedEditedHiddenAndDeletedIndependently() {
        var db = NeoCalendarNotices.save(base,date,"cal","n1","Visible","original",true)
        db = NeoCalendarNotices.save(db,date,"cal","n2","Hidden","inside",false)
        val projected = neoVisibleDays(db,setOf("cal"),includeNoteContent=false).getValue(date)
        assertEquals(listOf("n1"),projected.notes.map { it.id })
        assertEquals(0,projected.events)
        db = NeoCalendarNotices.setVisible(db,"n2",true)
        db = NeoCalendarNotices.save(db,date,"cal","n1","Edited","edited body",false)
        assertEquals(listOf("n2"),neoVisibleDays(db,setOf("cal"),includeNoteContent=false).getValue(date).notes.map { it.id })
        assertEquals("edited body",db.dayItems.single { it.id == "n1" }.details)
        assertEquals(2,db.dayItems.count { it.type == DayItemTypeV11.NOTICE })
        db = V11DayOrganizerController.delete(db,"n1")
        assertEquals(listOf(linked, independent),db.dayItems.filter { it.type == DayItemTypeV11.NOTE })
        assertEquals(listOf("n2"),db.dayItems.filter { it.type == DayItemTypeV11.NOTICE }.map { it.id })
    }

    @Test fun explicitConversionPreservesIdentityAndRawContentAndProtectsAmbiguousNotes() {
        val next = NeoCalendarNotices.convert(base,"linked",false,false)
        assertEquals(linked.copy(type=DayItemTypeV11.NOTICE,noticeOnCalendar=false),next.dayItems.first())
        assertEquals(independent,next.dayItems[1])
        assertFalse(NeoCalendarNotices.canConvert(base,independent))
        assertFalse(NeoCalendarNotices.canConvert(base,linked.copy(noteLocked=true)))
        assertFalse(NeoCalendarNotices.canConvert(base,linked.copy(noteHidden=true)))
        assertFalse(NeoCalendarNotices.canConvert(base,linked,true))
        assertFalse(NeoCalendarNotices.canConvert(base.copy(tasks=listOf(TaskV11("t","Task",date=date,linkedNoteId="linked"))),linked))
    }

    @Test fun noticesOnlyProjectInTheirCalendarAndAreSearchableAsNotices() {
        val db = NeoCalendarNotices.save(base,date,"cal","n","Announcement","detail",true)
        assertFalse(neoVisibleDays(db,emptySet()).containsKey(date))
        assertEquals("NOTICE",ModernOperations.search(db,"Announcement",false).single().type)
        assertTrue(NeoCalendarNotices.visibleOnCalendar(db.dayItems.last(),false))
        assertFalse(NeoCalendarNotices.visibleOnCalendar(linked,false))
        assertTrue(ModernOperations.search(NeoCalendarNotices.setVisible(db,"n",false),"Announcement",false).isEmpty())
    }
}
