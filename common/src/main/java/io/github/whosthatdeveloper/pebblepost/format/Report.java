package io.github.whosthatdeveloper.pebblepost.format;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What did not carry over exactly, for the player and the admin. Backends add a line for every field they had to
 * change or drop; nothing is changed without a line here.
 */
public final class Report {

    public enum Kind {
        /** Kept, but in a different form: a ball that became another, a size rounded to the nearest growth. */
        CHANGED,
        /** Not carried over at all. */
        DROPPED,
        /** Worth knowing, nothing lost: healed on arrival, PP refilled. */
        NOTE
    }

    public record Line(Kind kind, String field, String detail) {
        @Override
        public String toString() {
            return kind.name().toLowerCase(Locale.ROOT) + " " + field + ": " + detail;
        }
    }

    private final List<Line> lines = new ArrayList<>();

    public void changed(String field, String detail) {
        lines.add(new Line(Kind.CHANGED, field, detail));
    }

    public void dropped(String field, String detail) {
        lines.add(new Line(Kind.DROPPED, field, detail));
    }

    public void note(String field, String detail) {
        lines.add(new Line(Kind.NOTE, field, detail));
    }

    public List<Line> lines() {
        return Collections.unmodifiableList(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    /** How many lines lose or change something (the notes don't count). */
    public long losses() {
        return lines.stream().filter(line -> line.kind() != Kind.NOTE).count();
    }
}
