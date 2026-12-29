package com.agenticqa.pages.components.shared;

import com.agenticqa.config.Config;
import com.agenticqa.library.healing.HealingLocator;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.regex.Pattern;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;
import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * Date and time fields made of separate parts (React Aria: {@code data-type="hour"} or {@code data-cy="hour"},
 * {@code "minute"}, {@code "day"} ...), found by the id of the {@code role=group} element around the parts, or of any
 * element around that one field when the group's own id is generated ({@code react-aria...}):
 * {@code shared().dateTimeFields().enterTime("start_time", "17:02")}, {@code enterDate("start_date", "16/12/2025")}.
 * A field without a usable id is given as a locator of the element around its parts, in every method:
 * {@code enterTime(page.locator(".item-field"), "17:02")}.
 */
@Slf4j
public final class DateTimeFields {

    private static final DateTimeFormatter TIME = format("HH:mm");
    private static final DateTimeFormatter DATE = format("dd/MM/uuuu");

    /** How often a time's parts are typed at most, when the app moves the focus or redraws while they are typed. */
    private static final int TIME_ROUNDS = 3;

    /** How long a part may take to show what was typed before it is typed again. */
    private static final int SETTLE_MS = 1000;

    /** How long a field must show the same value to count as settled (see {@link #waitUntilSettled}). */
    private static final int STEADY_MS = 1000;

    /** How often a settling field is read. */
    private static final int POLL_MS = 100;

    /** The window; its locators never heal (a similar part, like the minutes, must not replace another). */
    private final Page plainPage;

    /** Binds the date and time fields to a window. */
    public DateTimeFields(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /** The element around one field's parts, by its id: the group, or an element around only that group. */
    public Locator group(String groupId) {
        return plainPage.locator("[id='" + quoted(groupId) + "']");
    }

    /** One part of a field by its data-type, or its data-cy: hour, minute, day, month or year. */
    public Locator part(String groupId, String type) {
        return part(group(groupId), type);
    }

    /** {@link #part(String, String)} of the field inside a locator; a healing locator is used as a plain one. */
    public Locator part(Locator field, String type) {
        String name = quoted(type);
        return HealingLocator.plain(field).locator("[data-type='" + name + "'], [role='spinbutton'][data-cy='" + name + "']");
    }

    /**
     * Waits until the field shows the same value for a second, at most the assertion wait (ui.waits.assertionMs):
     * for a field the app is still setting, for example just after a switch changed how it is filled. Typing before
     * that would mix the typed digits with the app's value. Fails with the values it saw if the field keeps changing.
     */
    public DateTimeFields waitUntilSettled(String groupId) {
        return waitUntilSettled(groupId, Config.getAssertionMs());
    }

    /** {@link #waitUntilSettled(String)} with its own limit, in milliseconds. */
    public DateTimeFields waitUntilSettled(String groupId, int timeoutMs) {
        return waitUntilSettled(group(groupId), timeoutMs);
    }

    /** {@link #waitUntilSettled(String)} for the field inside a locator. */
    public DateTimeFields waitUntilSettled(Locator field) {
        return waitUntilSettled(field, Config.getAssertionMs());
    }

    /** {@link #waitUntilSettled(Locator)} with its own limit, in milliseconds. */
    public DateTimeFields waitUntilSettled(Locator field, int timeoutMs) {
        Locator group = HealingLocator.plain(field);
        group.waitFor();
        long deadline = System.currentTimeMillis() + timeoutMs;
        String shown = group.innerText().strip();
        long steadySince = System.currentTimeMillis();
        while (System.currentTimeMillis() - steadySince < STEADY_MS) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("The field '" + group + "' kept changing for " + timeoutMs
                        + " ms (last showed '" + shown + "'): the app is still setting it");
            }
            plainPage.waitForTimeout(POLL_MS);
            String now = group.innerText().strip();
            if (!now.equals(shown)) {
                log.info("Field '{}' changed from '{}' to '{}' while settling", group, shown, now);
                shown = now;
                steadySince = System.currentTimeMillis();
            }
        }
        return this;
    }

    /**
     * Enters a 24-hour {@code HH:mm} time, for example "17:02", and checks the field shows it. The minutes go first:
     * typing hour 00 next to minutes 00 would make 00:00 for a moment, which some apps take as no time and reset.
     * A part that does not show its digits afterwards is typed again (up to 3 rounds): some apps move the focus back
     * to the minutes as soon as the time is complete, after the hour's first digit, so its second one was lost. A part
     * that still ignores typed digits is then stepped to its number with the arrow keys.
     */
    public void enterTime(String groupId, String time) {
        enterTime(group(groupId), time);
    }

    /** {@link #enterTime(String, String)} for the field inside a locator. */
    public void enterTime(Locator field, String time) {
        LocalTime value = LocalTime.parse(time, TIME);
        Locator minute = part(field, "minute");
        Locator hour = part(field, "hour");
        String minuteDigits = "%02d".formatted(value.getMinute());
        String hourDigits = "%02d".formatted(value.getHour());
        type(minute, minuteDigits);
        type(hour, hourDigits);
        for (int round = 2; round <= TIME_ROUNDS; round++) {
            boolean minuteShown = shows(minute, value.getMinute());
            boolean hourShown = shows(hour, value.getHour());
            if (minuteShown && hourShown) break;
            if (!minuteShown) type(minute, minuteDigits);
            if (!hourShown) type(hour, hourDigits);
        }
        if (!shows(minute, value.getMinute())) arrowTo(minute, value.getMinute(), 60);
        if (!shows(hour, value.getHour())) arrowTo(hour, value.getHour(), 24);
        verifyShows(minute, value.getMinute());
        verifyShows(hour, value.getHour());
    }

    /**
     * Enters a {@code dd/MM/yyyy} date, for example "16/12/2025", and checks the field shows it, whatever order its
     * parts are in. The day goes last: the month and year decide how many days there are.
     */
    public void enterDate(String groupId, String date) {
        enterDate(group(groupId), date);
    }

    /** {@link #enterDate(String, String)} for the field inside a locator. */
    public void enterDate(Locator field, String date) {
        LocalDate value = LocalDate.parse(date, DATE);
        typePart(part(field, "year"), "%04d".formatted(value.getYear()));
        typePart(part(field, "month"), "%02d".formatted(value.getMonthValue()));
        typePart(part(field, "day"), "%02d".formatted(value.getDayOfMonth()));
        verifyShows(part(field, "month"), value.getMonthValue());   // still, after the day
        verifyShows(part(field, "year"), value.getYear());
    }

    /**
     * Clicks one part and types all its digits, which replace its value. No fill() (it is no input) and no delay
     * between the digits (the field then lost the second one).
     */
    private static void typePart(Locator part, String digits) {
        part.click();
        part.pressSequentially(digits, slowly());
        verifyShows(part, Integer.parseInt(digits));
    }

    /** Clicks one part and types all its digits, which replace its value; no check. */
    private static void type(Locator part, String digits) {
        part.click();
        part.pressSequentially(digits, slowly());
    }

    /**
     * Steps a part to the number with ArrowUp or ArrowDown, the shorter way, wrapping around like React Aria (59, 00,
     * 01): for a part that ignores typed digits. An empty part gets its first value from one ArrowUp.
     */
    private static void arrowTo(Locator part, int number, int range) {
        Integer shown = valueOf(part);
        log.info("Time part '{}' shows {} after typing {}: using the arrow keys", part, shown, number);
        if (shown == null) {
            part.press("ArrowUp");
            pause(part);
            shown = valueOf(part);
            if (shown == null) return;   // the check after reports what it shows
        }
        int up = Math.floorMod(number - shown, range);
        int down = range - up;
        String key = up <= down ? "ArrowUp" : "ArrowDown";
        for (int step = 0; step < Math.min(up, down); step++) {
            part.press(key);   // press() focuses the part first, so a moved focus does not matter
            pause(part);
        }
    }

    /** The number a part shows: its aria-valuenow, else the digits of its text; null while it is empty. */
    private static Integer valueOf(Locator part) {
        String now = part.getAttribute("aria-valuenow");
        String digits = (now != null && !now.isBlank() ? now : part.innerText()).replaceAll("\\D", "");
        return digits.isEmpty() ? null : Integer.parseInt(digits);
    }

    /**
     * Typing with a pause between keys (ui.waits.keyDelayMs): the app redraws the field after every key, and a key
     * typed before it has finished is lost (13 became 01).
     */
    private static Locator.PressSequentiallyOptions slowly() {
        return new Locator.PressSequentiallyOptions().setDelay(Config.getKeyDelayMs());
    }

    /** The same pause after a single key. */
    private static void pause(Locator part) {
        part.page().waitForTimeout(Config.getKeyDelayMs());
    }

    /** Whether a part shows the number within a second, without failing. */
    private static boolean shows(Locator part, int number) {
        try {
            assertThat(part).hasText(showing(number), new LocatorAssertions.HasTextOptions().setTimeout(SETTLE_MS));
            return true;
        } catch (AssertionError notYet) {
            return false;
        }
    }

    /** Waits until a part shows the number, with or without leading zeros. */
    private static void verifyShows(Locator part, int number) {
        assertThat(part).hasText(showing(number));
    }

    /** The number, with or without leading zeros and text around it. */
    private static Pattern showing(int number) {
        return Pattern.compile("^\\D*0*" + number + "\\D*$");
    }

    /** A strict format: "31/02/2025" or "9:5" fails instead of being changed to another value. */
    private static DateTimeFormatter format(String pattern) {
        return DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT);
    }
}
