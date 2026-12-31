package com.exmore.app.v11.ui

import org.junit.Assert.*
import org.junit.Test

/** Regression guard: a canonical owner, a reachable destination, and predictable back paths. */
class NeoSettingsHierarchyTest {
    @Test fun topLevelGroupsAreUniqueAndOrdered() {
        assertEquals(listOf("APPEARANCE", "LANGUAGE", "SECTIONS", "NOTIFICATIONS", "WIDGETS", "SHORTCUTS",
            "SECURITY", "VAULT_SETTINGS", "DATA", "ADVANCED", "LICENSE", "ABOUT"), NeoSettingsHierarchy.rootGroups)
        assertEquals(NeoSettingsHierarchy.rootGroups.size, NeoSettingsHierarchy.rootGroups.distinct().size)
        assertEquals(listOf("CALENDAR", "TASKS", "NOTES", "SALARY", "CASHBOOK"), NeoSettingsHierarchy.sectionGroups)
    }

    @Test fun everyConfiguredSubpageExistsAndHasASingleParent() {
        (listOf("APPEARANCE", "CALENDAR", "TASKS", "NOTES", "SALARY", "CASHBOOK", "DATA", "ADVANCED"))
            .forEach { group ->
                NeoSettingsHierarchy.children(group).forEach { id ->
                    assertNotNull("Missing route: $id in $group", NeoFeatureCatalog.get(id))
                }
            }
        assertEquals("SECTIONS_GROUP", NeoSettingsHierarchy.parent("NOTES_GROUP"))
        assertEquals("NOTES_GROUP", NeoSettingsHierarchy.parent("NOTES_PREFERENCES"))
        assertEquals("CALENDAR_GROUP", NeoSettingsHierarchy.parent("FIRST_WEEKDAY"))
        assertEquals("APPEARANCE_GROUP", NeoSettingsHierarchy.parent("LAUNCH"))
        assertEquals("CASHBOOK_GROUP", NeoSettingsHierarchy.parent("FINANCE_DISPLAY"))
        assertEquals("HOME", NeoSettingsHierarchy.parent("ABOUT"))
        assertEquals("HOME", NeoSettingsHierarchy.parent("LICENSE"))
        assertTrue(NeoFeatureRoutePolicy.isSettingsPage("LICENSE"))
        assertFalse(NeoSettingsHierarchy.children("ADVANCED").contains("ABOUT"))
        assertFalse(NeoSettingsHierarchy.children("ADVANCED").contains("HEALTH"))
        assertFalse(NeoSettingsHierarchy.children("ADVANCED").contains("LEGAL"))
        assertEquals(listOf("LEGAL"),NeoSettingsHierarchy.children("SECURITY"))
        assertEquals(1,NeoSettingsHierarchy.children("DATA").count{it=="HEALTH"})
        assertEquals("About", NeoFeatureCatalog.get("ABOUT")?.en)
        assertEquals("HOME", NeoSettingsHierarchy.parent("DATA_GROUP"))
        assertEquals("HOME", NeoSettingsHierarchy.parent("SHORTCUTS"))
    }

    @Test fun settingsBelongToTheCorrectOwner() {
        val owners = mapOf(
            "FINANCE_DISPLAY" to "CASHBOOK",
            "TASK_OVERVIEW" to "TASKS",
            "NOTES_PREFERENCES" to "NOTES",
            "FIRST_WEEKDAY" to "CALENDAR",
            "BACKUP" to "DATA",
            "HEALTH" to "DATA",
            "STORAGE" to "DATA",
            "SECURITY" to "SECURITY",
            "WIDGETS" to "WIDGETS",
            "LAUNCH" to "APPEARANCE",
            "LEGAL" to "SECURITY",
            "VAULT_SETTINGS" to "VAULT_SETTINGS",
        )
        owners.forEach { (route, expected) ->
            assertEquals(route, expected, NeoFeatureCatalog.get(route)?.group)
        }
    }

    @Test fun ArabicAndEnglishSearchesReachCanonicalDestinations() {
        val queryToRoute = mapOf(
            "سلة مهملات الملاحظات" to "NOTES_PREFERENCES",
            "Notes trash retention" to "NOTES_PREFERENCES",
            "أول يوم في الأسبوع" to "FIRST_WEEKDAY",
            "First weekday" to "FIRST_WEEKDAY",
            "ملخص المهام" to "TASK_OVERVIEW",
            "Finance summary in tasks" to "TASK_OVERVIEW",
            "سلامة البيانات" to "HEALTH",
            "Shift notes in schedules" to "CALENDAR_DISPLAY",
            "Backup and restore" to "BACKUP",
            "اختصارات المشغّل" to "SHORTCUTS",
            "Launcher shortcuts" to "SHORTCUTS",
            "شاشة بداية التطبيق" to "LAUNCH",
            "Nile Jade" to "APPEARANCE",
            "الترخيص والتفعيل" to "LICENSE",
            "License and activation" to "LICENSE",
        )
        queryToRoute.forEach { (query, route) ->
            assertTrue("$query -> $route", NeoSettingsSearch.search(query).any { it.destination == route })
        }
    }
}
