package com.callsync.app

import com.callsync.app.data.PhoneGroups
import com.callsync.app.data.PhoneGroups.Row
import com.callsync.app.data.PhoneIds
import com.callsync.app.data.Phones
import com.callsync.app.data.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.6.1: one phone shown once, whatever Phone IDs it uploaded under, and renames that follow the host. */
class PhoneGroupsTest {
    private val link = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AAAA/edit"
    private val otherLink = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-BBBB/edit"

    /** Rows of phone [key] with call IDs [ids], at times [from], [from]+1, … */
    private fun rows(key: String, name: String, ids: List<String>, from: Long) =
        ids.mapIndexed { i, id -> Row(key, id, name, from + i) }

    private fun ids(prefix: String, n: Int) = (1..n).map { "$prefix$it" }

    @Test
    fun differentPhonesStayApart() {
        val result = PhoneGroups.of(rows("pa", "Shop", ids("a", 5), 0) + rows("pb", "Home", ids("b", 5), 100))
        assertEquals(listOf("pa", "pb"), result.groups.map { it.key })
        assertEquals(listOf("Shop", "Home"), result.groups.map { it.name })
    }

    @Test
    fun aReinstallIsTheSamePhone() {
        // The old install uploaded calls 1-10; after reinstalling, the calls still in the log (6-10) came again, then new ones.
        val old = rows("pOld", "Galaxy", ids("c", 10), 0)
        val new = rows("pNew", "Shop", ids("c", 10).drop(5) + ids("n", 3), 5)
        val result = PhoneGroups.of(old + new)
        val group = result.groups.single()
        assertEquals("pNew", group.key) // shown under the install that uploads now
        assertEquals("Shop", group.name) // with its newest name
        assertEquals(setOf("pOld", "pNew"), group.members)
        assertEquals("Galaxy", group.memberNames["pOld"])
        assertEquals("pNew", result.canonical["pOld"])
    }

    @Test
    fun tooFewSharedCallsAreNotEnough() {
        val a = rows("pa", "A", ids("a", 10) + listOf("x1", "x2"), 0)
        val b = rows("pb", "B", ids("b", 10) + listOf("x1", "x2"), 100)
        assertEquals(2, PhoneGroups.of(a + b).groups.size)
        // A phone with fewer rows than the bar is the same phone when all of them are shared.
        val small = rows("pc", "C", listOf("a1", "a2"), 200)
        assertEquals(setOf("pa", "pc"), PhoneGroups.of(a + small).groups.first { "pa" in it.members }.members)
        assertEquals(3, PhoneGroups.MIN_SHARED)
    }

    @Test
    fun rowsWithoutAPhoneIdJoinTheOldestPhone() {
        // Old rows from before Phone IDs (never claimed), then this phone's rows and a second phone's.
        val blank = rows("", "", ids("old", 4), 0)
        val shop = rows("pa", "Shop", ids("a", 3), 10)
        val home = rows("pb", "Home", ids("b", 3), 50)
        val result = PhoneGroups.of(blank + home + shop)
        assertEquals(listOf("pa", "pb"), result.groups.map { it.key })
        assertEquals(setOf("", "pa"), result.groups.first().members)
        assertEquals("pa", result.canonical[""])

        // A sheet with only blank rows (old script) is one phone.
        assertEquals(listOf(""), PhoneGroups.of(blank).groups.map { it.key })
    }

    @Test
    fun phonesShownSeparatelyAreNeverMerged() {
        val old = rows("pOld", "Galaxy", ids("c", 10), 0)
        val new = rows("pNew", "Shop", ids("c", 10), 20)
        assertEquals(2, PhoneGroups.of(old + new, separate = setOf("pOld")).groups.size)
        val blank = rows("", "", ids("o", 3), -10)
        assertEquals(listOf("", "pNew"), PhoneGroups.of(blank + new, separate = setOf("")).groups.map { it.key })
    }

    @Test
    fun theCustomersSheetBecomesOnePhoneAgain() {
        // 1.6.0 showed "Phone 1" (rows without a Phone ID) and "Galaxy" (rows from after the update).
        val before = Source(
            "s", "Phone 1", link, 0, labelSet = false,
            phones = listOf(Source.SharedPhone("", "Phone 1", 0), Source.SharedPhone("pX", "Galaxy", 1)),
        )
        val groups = PhoneGroups.of(rows("", "", ids("old", 50), 0) + rows("pX", "Galaxy", ids("new", 5), 100)).groups
        val after = Source.withPhones(before, groups, listOf(before))
        assertFalse(after.shared)
        assertEquals(listOf(Source.Merged("", "pX", "")), after.merged)
        assertEquals("pX", after.canonical(""))
        // Shown under the host's own name, in the sheet's colour.
        assertEquals(listOf(com.callsync.app.data.Phone("s", "s", null, "Galaxy", 0)), Phones.of(listOf(after)))
    }

    @Test
    fun hostRenamesShowUnlessRenamedHere() {
        val auto = Source("a", "Phone 1", link, 0, labelSet = false)
        val typed = Source("b", "Shop", otherLink, 1, labelSet = true)
        val all = listOf(auto, typed)
        fun one(name: String) = PhoneGroups.of(rows("pa", name, ids("a", 3), 0)).groups
        assertEquals("Galaxy S23", Source.withPhones(auto, one("Galaxy S23"), all).label)
        assertEquals("Counter", Source.withPhones(Source.withPhones(auto, one("Galaxy S23"), all), one("Counter"), all).label)
        assertEquals("Shop", Source.withPhones(typed, one("Counter"), all).label)
        // A host name another phone already shows isn't used twice.
        assertEquals("Phone 1", Source.withPhones(auto, one("Shop"), all).label)

        // In a shared sheet too: a phone named here keeps its name, the others follow their host.
        val shared = Source(
            "c", "Phone 1", link, 0, labelSet = false,
            phones = listOf(Source.SharedPhone("pa", "Front desk", 0, named = true), Source.SharedPhone("pb", "Galaxy", 1)),
        )
        val renamed = PhoneGroups.of(rows("pa", "Galaxy A", ids("a", 3), 0) + rows("pb", "Office", ids("b", 3), 10)).groups
        assertEquals(listOf("Front desk", "Office"), Source.withPhones(shared, renamed, listOf(shared)).phones.map { it.label })
    }

    @Test
    fun aMergedPhoneKeepsItsNameAndColour() {
        // Two phones in a shared sheet; the second reinstalled and uploads under a new Phone ID.
        val shared = Source(
            "c", "Shop", link, 0,
            phones = listOf(Source.SharedPhone("pa", "Shop", 0, named = true), Source.SharedPhone("pb", "Counter", 2, named = true)),
        )
        val groups = PhoneGroups.of(
            rows("pa", "Shop", ids("a", 5), 0) + rows("pb", "Galaxy", ids("b", 5), 10) + rows("pb2", "Galaxy", ids("b", 5), 20),
        ).groups
        val after = Source.withPhones(shared, groups, listOf(shared))
        assertEquals(listOf(Source.SharedPhone("pa", "Shop", 0, true), Source.SharedPhone("pb2", "Counter", 2, true)), after.phones)
        assertEquals(listOf(Source.Merged("pb", "pb2", "Galaxy")), after.mergedInto("pb2"))

        // Shown as two phones before 1.6.1, really one: it keeps the name and colour chosen for it.
        val twice = Source(
            "d", "Phone 1", link, 0, labelSet = false,
            phones = listOf(Source.SharedPhone("pa", "Phone 1", 0), Source.SharedPhone("pc", "Mum", 3, named = true)),
        )
        val one = PhoneGroups.of(rows("pa", "Galaxy", ids("c", 5), 0) + rows("pc", "Galaxy", ids("c", 5), 10)).groups
        val merged = Source.withPhones(twice, one, listOf(twice))
        assertFalse(merged.shared)
        assertEquals(listOf(com.callsync.app.data.Phone("d", "d", null, "Mum", 3)), Phones.of(listOf(merged)))
    }

    @Test
    fun savedSourcesReadAsBefore() {
        val s = Source("a", "Shop", link, 1, labelSet = false, merged = listOf(Source.Merged("", "pa", "")), separate = setOf("pz"),
            phones = listOf(Source.SharedPhone("pa", "Shop", 1, named = true)))
        assertEquals(listOf(s), Source.listFromJson(Source.listToJson(listOf(s))))
        // Saved by 1.6.0: names like "Phone 2" were the app's own, others were typed.
        val old = Source.listFromJson("""[{"id":"x","label":"Phone 2","link":"l"},{"id":"y","label":"Shop","link":"l"}]""")
        assertEquals(listOf(false, true), old.map { it.labelSet })
        assertTrue(old.all { it.merged.isEmpty() && it.separate.isEmpty() })
    }

    @Test
    fun phoneIdsFromTheDevice() {
        val id = PhoneIds.fromDevice("a1b2c3d4e5f60718")!!
        assertEquals(id, PhoneIds.fromDevice("A1B2C3D4E5F60718 "))
        assertEquals(10, id.length)
        assertTrue(id.startsWith("p"))
        assertFalse(id.contains("a1b2c3d4")) // the device's id itself isn't in it
        assertNotEquals(id, PhoneIds.fromDevice("a1b2c3d4e5f60719"))
        assertNull(PhoneIds.fromDevice(""))
        assertNull(PhoneIds.fromDevice("9774d56d682e549c"))
        assertTrue(PhoneIds.isValid(id) && PhoneIds.isValid(PhoneIds.random()))
        assertFalse(PhoneIds.isValid("p 1") || PhoneIds.isValid("x"))
    }
}
