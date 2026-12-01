package com.pulse.keyboard;

import org.junit.Test;
import static org.junit.Assert.*;

public class DoubleSpacePeriodTest {
    @Test public void secondTapReplacesOnlyOwnSpaceAndConsumesPair() {
        DoubleSpacePeriod shortcut = new DoubleSpacePeriod();
        shortcut.recordSpace("Salamat pare", "", 100);
        assertTrue(shortcut.shouldReplace("Salamat pare ", "", 600));
        assertFalse(shortcut.shouldReplace("Salamat pare ", "", 601));
    }

    @Test public void slowTapResetAndMismatchedCursorStayLiteral() {
        DoubleSpacePeriod shortcut = new DoubleSpacePeriod();
        shortcut.recordSpace("Hello", "", 100);
        assertFalse(shortcut.shouldReplace("Hello ", "", 601));
        shortcut.recordSpace("Hello", "", 700);
        assertFalse(shortcut.shouldReplace("Other ", "", 800));
        shortcut.recordSpace("Hello", "", 900);
        shortcut.reset();
        assertFalse(shortcut.shouldReplace("Hello ", "", 1000));
    }

    @Test public void noShortcutAfterPunctuationBlankOrInsideWord() {
        for (String before : new String[]{"", " ", "Hello.", "Hello!", "Hello?"}) {
            DoubleSpacePeriod shortcut = new DoubleSpacePeriod();
            shortcut.recordSpace(before, "", 100);
            assertFalse(shortcut.shouldReplace(before + " ", "", 200));
        }
        DoubleSpacePeriod shortcut = new DoubleSpacePeriod();
        shortcut.recordSpace("Hel", "l", 100);
        assertFalse(shortcut.shouldReplace("Hel ", "l", 200));
        shortcut.recordSpace("Hello", "", 300);
        assertFalse(shortcut.shouldReplace("Hello ", null, 400));
    }

    @Test public void rollingContextStillMatchesAfterFirstSpace() {
        DoubleSpacePeriod shortcut = new DoubleSpacePeriod();
        String word = "abcdefghijklmnopqrstuvwxyz123456";
        shortcut.recordSpace(word, "", 100);
        assertTrue(shortcut.shouldReplace(word.substring(1) + " ", "", 200));
    }
}
