package com.exmore.app.v11

import java.util.UUID

/** Notices are calendar records; existing linked Notes retain their identities until
 * explicitly converted because older versions never recorded the creation screen. */
object NeoCalendarNotices {
    fun migrateLegacyDays(db: V11Database): V11Database {
        val items = db.dayItems.toMutableList()
        val days = db.days.map { day ->
            if (day.note.isBlank()) return@map day
            val id = UUID.nameUUIDFromBytes("exmore-day-notice:${day.id}".toByteArray(Charsets.UTF_8)).toString()
            val prior = items.firstOrNull { it.id == id }
            val notice = DayItemV11(id, day.date, day.calendarId, DayItemTypeV11.NOTICE,
                day.note.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: day.note,
                details = day.note, createdAt = 0L, updatedAt = 0L)
            if (prior != null && prior != notice) return@map day // Never overwrite an unrelated record.
            if (prior == null) items.add(notice)
            day.copy(note = "")
        }
        return db.copy(days = days, dayItems = items)
    }

    fun canConvert(db: V11Database, item: DayItemV11, folderAssigned: Boolean = false): Boolean =
        item.type == DayItemTypeV11.NOTE && item.noteCalendarLinked &&
            item.noteVisible && !item.notePrivate && !folderAssigned &&
            db.tasks.none { it.linkedNoteId == item.id }

    fun convert(db: V11Database, id: String, folderAssigned: Boolean, visible: Boolean = true): V11Database {
        val item = db.dayItems.single { it.id == id }
        require(canConvert(db, item, folderAssigned)) { "Keep protected, filed or task-linked notes in Notes" }
        // Keep the exact original text, identifiers, timestamps, attachments and metadata.
        return db.copy(dayItems = db.dayItems.map {
            if (it.id == id) it.copy(type = DayItemTypeV11.NOTICE, noticeOnCalendar = visible)
            else it
        })
    }

    fun save(db: V11Database, date: String, calendarId: String?, id: String, title: String,
        details: String, visible: Boolean): V11Database {
        require(title.isNotBlank())
        val old = db.dayItems.firstOrNull { it.id == id }
        require(old == null || old.type == DayItemTypeV11.NOTICE)
        val next = (old ?: DayItemV11(id, date, calendarId, DayItemTypeV11.NOTICE, title.trim()))
            .copy(title = title.trim(), details = details, noticeOnCalendar = visible,
                updatedAt = System.currentTimeMillis())
        return db.copy(dayItems = if (old == null) db.dayItems + next else db.dayItems.map {
            if (it.id == id) next else it
        })
    }

    fun visibleOnCalendar(item: DayItemV11, includeNotes: Boolean): Boolean =
        when (item.type) {
            DayItemTypeV11.NOTICE -> item.noticeOnCalendar
            DayItemTypeV11.NOTE -> !item.completed && includeNotes && item.noteCalendarLinked && item.noteVisible && !item.notePrivate
            else -> false
        }

    fun setVisible(db: V11Database, id: String, visible: Boolean): V11Database {
        require(db.dayItems.any { it.id == id && it.type == DayItemTypeV11.NOTICE })
        return db.copy(dayItems = db.dayItems.map {
            if (it.id == id) it.copy(noticeOnCalendar = visible, updatedAt = System.currentTimeMillis()) else it
        })
    }
}
