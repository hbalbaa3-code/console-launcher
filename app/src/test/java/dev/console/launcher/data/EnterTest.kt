package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** One test per situation: what Enter runs is exactly what the ↵ key cap marks. */
class EnterTest {
    private fun choose(
        query: String = "x",
        call: Boolean = false,
        command: Boolean = false,
        app: Int? = null,
        number: Boolean = false,
        actions: Boolean = false,
        web: Boolean = false,
    ) = Enter.choose(query, call, command, app, number, actions, web)

    @Test fun `call and commands always win`() {
        assertEquals(EnterTarget.CALL, choose(call = true, command = true, app = Search.EXACT))
        assertEquals(EnterTarget.COMMAND, choose(command = true, app = Search.EXACT, actions = true))
    }

    @Test fun `empty box runs nothing`() {
        assertEquals(EnterTarget.NONE, choose(query = "", app = Search.EXACT))
        assertEquals(EnterTarget.NONE, choose(query = "  ", app = Search.PREFIX, web = true))
    }

    @Test fun `strong app beats a settings screen and a number`() {
        assertEquals(EnterTarget.APP, choose(app = Search.PREFIX, actions = true))
        assertEquals(EnterTarget.APP, choose(app = Search.INITIALS, number = true))
    }

    @Test fun `typed number dials unless an app strongly matches`() {
        assertEquals(EnterTarget.DIAL, choose(number = true))
        assertEquals(EnterTarget.DIAL, choose(app = Search.CONTAINS, number = true))
    }

    @Test fun `weak app match runs only if no settings screen matches`() {
        assertEquals(EnterTarget.APP, choose(app = Search.CONTAINS, web = true))
        assertEquals(EnterTarget.ACTION, choose(app = Search.FUZZY, actions = true, web = true))
    }

    @Test fun `settings screen then web`() {
        assertEquals(EnterTarget.ACTION, choose(actions = true, web = true))
        assertEquals(EnterTarget.WEB, choose(web = true))
        assertEquals(EnterTarget.NONE, choose())
    }
}
