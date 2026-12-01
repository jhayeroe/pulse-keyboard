package com.pulse.keyboard;

/** Tracks only a space that Pulse just inserted, never a pre-existing space. */
final class DoubleSpacePeriod {
    static final long WINDOW_MS = 500;
    static final int CONTEXT_LENGTH = 32;
    private String expectedSuffix;
    private long firstSpaceAt;

    void reset() {
        expectedSuffix = null;
    }

    void recordSpace(CharSequence before, CharSequence after, long now) {
        reset();
        if (before == null || before.length() == 0 || after == null
                || !Character.isLetterOrDigit(Character.codePointBefore(before, before.length()))
                || (after.length() > 0 && !Character.isWhitespace(Character.codePointAt(after, 0)))) {
            return;
        }
        int start = Math.max(0, before.length() - CONTEXT_LENGTH + 1);
        expectedSuffix = before.subSequence(start, before.length()).toString() + " ";
        firstSpaceAt = now;
    }

    boolean shouldReplace(CharSequence before, CharSequence after, long now) {
        boolean replace = expectedSuffix != null && now >= firstSpaceAt
                && now - firstSpaceAt <= WINDOW_MS
                && before != null && before.toString().endsWith(expectedSuffix)
                && after != null && (after.length() == 0
                    || Character.isWhitespace(Character.codePointAt(after, 0)));
        reset();
        return replace;
    }
}
