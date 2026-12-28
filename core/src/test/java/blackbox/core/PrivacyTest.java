package blackbox.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PrivacyTest {
    @Test
    void whateverMayCarryAPasswordIsHidden() {
        for (String line : new String[]{"/login Zq7vK9xP", "/register Zq7vK9xP Zq7vK9xP", "/l Zq7vK9xP", "/lgoin Zq7vK9xP", "/ login Zq7vK9xP", "  /login Zq7vK9xP",
                "/LOGIN Zq7vK9xP", "//login Zq7vK9xP", "login Zq7vK9xP", "lgoin Zq7vK9xP", "Register Zq7vK9xP", "l0gin Zq7vK9xP", ".login Zq7vK9xP", "!login Zq7vK9xP",
                "\\login Zq7vK9xP", ".дщпшт Zq7vK9xP", "дщпшт Zq7vK9xP", "/unknown Zq7vK9xP", "/tell Bob Zq7vK9xP", "my password is Zq7vK9xP", "мой пароль Zq7vK9xP", "/give password Zq7vK9xP",
                "/", "/ Zq7vK9xP", "Zq7vK9xP"}) {
            assertNotNull(Privacy.hides(line, false), line);
        }
    }

    @Test
    void ordinaryLinesStay() {
        for (String line : new String[]{"hello there", "...", "ok.", "/give player 1 64", "/time set 0", "/help", "go left", "привет", "", "a / b"}) {
            assertNull(Privacy.hides(line, false), line);
        }
        assertEquals("pasted", Privacy.hides("hello there", true));
    }

    @Test
    void aNameIsToldOnlyWhenKnown() {
        assertEquals("tell", Privacy.command("/tell Bob hi"));
        assertNull(Privacy.command("/login x"));
        assertNull(Privacy.command("/lgoin x"));
        assertNull(Privacy.command("hello"));
    }

    @Test
    void whatTheGameShowsMayRepeatTheLine() {
        assertNotNull(Privacy.hidesShown("Command '/login Zq7vK9xP' not found"));
        assertNotNull(Privacy.hidesShown("Usage: /login <word>"));
        assertNotNull(Privacy.hidesShown("Unknown: /lgoin Zq7vK9xP"));
        assertNull(Privacy.hidesShown("Command 'foo' not found. Try /help"));
        assertNull(Privacy.hidesShown("Saved screenshot as 2026-12-23.png"));
    }

    @Test
    void theNameOfThePlayerIsNotWritten() {
        assertEquals("<player> hi", Privacy.plain("\u00a7a<Tester> hi", "tester"));
        assertEquals(203, Privacy.plain("x".repeat(500), "Tester").length());
    }
}
