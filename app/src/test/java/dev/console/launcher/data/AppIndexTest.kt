package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppIndexTest {
    @Test fun renamedActivityInSameProfileIsFound() {
        assertEquals(
            "com.bank/.NewMain#0",
            AppIndex.samePackage("com.bank/.OldMain#0", listOf("com.bank/.NewMain#0", "com.bank/.NewMain#10")),
        )
    }

    @Test fun singleEntryInAnotherProfileIsUsedWhenNoneInThisOne() {
        assertEquals("com.bank/.Main#10", AppIndex.samePackage("com.bank/.Old#0", listOf("com.bank/.Main#10")))
    }

    @Test fun twoLauncherEntriesAreAmbiguous() {
        assertNull(AppIndex.samePackage("com.suite/.Old#0", listOf("com.suite/.Mail#0", "com.suite/.Calendar#0")))
    }
}
