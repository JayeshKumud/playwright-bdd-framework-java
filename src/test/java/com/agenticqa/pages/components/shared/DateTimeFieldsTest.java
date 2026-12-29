package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.format.DateTimeParseException;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link DateTimeFields} on fields that take typed digits like the app's: "1" shows 01, then "7" shows 17. */
public class DateTimeFieldsTest {

    /** Fields whose parts replace their value as digits are typed, and move on to the next part when complete. */
    private static final String PAGE = """
            <div id="start_time" role="group"></div>
            <div id="end_time" role="group"></div>
            <div id="twelve_hour" role="group"></div>
            <div id="midnight_reset" role="group"></div>
            <div id="focus_back" role="group"></div>
            <div id="digits_ignored" role="group"></div>
            <div id="late_set" role="group"></div>
            <div id="slow_app" role="group"></div>
            <div id="start_date" role="group"></div>
            <div id="start-time-input"><div>Start time</div><div id="react-aria1-:r0:" role="group"></div></div>
            <div class="start-time-field"><div data-slot="control">
              <div id="react-aria2-:r4p:" role="group"></div></div></div>
            <script>
              // parts: [type, highest value, value shown at first]
              // digits false: the parts ignore typed digits and change only with the arrow keys
              function field(id, parts, digits = true) {
                const group = document.getElementById(id);
                for (const [type, max, value] of parts) {
                  const part = document.createElement('span');
                  part.tabIndex = 0;
                  part.dataset.type = type;
                  part.textContent = value;
                  const length = String(max).length;
                  const highest = () => {
                    if (type !== 'day') return max;
                    const of = t => Number(group.querySelector(`[data-type=${t}], [data-cy=${t}]`).textContent);
                    return new Date(of('year'), of('month'), 0).getDate();
                  };
                  let typed = '';
                  part.addEventListener('focus', () => typed = '');
                  part.addEventListener('keydown', e => {
                    if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {   // wraps around, like React Aria
                      const shown = Number(part.textContent);
                      const next = Number.isNaN(shown) ? 0 : (shown + (e.key === 'ArrowUp' ? 1 : max)) % (max + 1);
                      part.textContent = String(next).padStart(length, '0');
                      typed = '';
                      return;
                    }
                    if (!digits || !/^[0-9]$/.test(e.key)) return;
                    typed = Number(typed + e.key) > highest() ? e.key : typed + e.key;
                    part.textContent = typed.padStart(length, '0');
                    if (typed.length === length) {
                      typed = '';   // complete: the next digit starts again, as in React Aria
                      part.nextElementSibling?.focus();
                    }
                  });
                  group.append(part, ' ');
                }
              }
              field('start_time', [['hour', 23, '09'], ['minute', 59, '17']]);
              field('end_time', [['hour', 23, '--'], ['minute', 59, '--']]);
              field('twelve_hour', [['hour', 12, '09'], ['minute', 59, '00']]);
              field('start_date', [['month', 12, '01'], ['day', 31, '31'], ['year', 9999, '2023']]);
              // the other kind: a date and time in one field, a generated group id, and data-cy instead of data-type
              field('react-aria1-:r0:', [['hour', 23, '11'], ['minute', 59, '28'], ['day', 31, '28'],
                  ['month', 12, '12'], ['year', 9999, '2026']]);
              for (const part of document.getElementById('react-aria1-:r0:').children) {
                part.dataset.cy = part.dataset.type;
                part.removeAttribute('data-type');
                part.setAttribute('role', 'spinbutton');
              }
              field('react-aria2-:r4p:', [['hour', 23, '08'], ['minute', 59, '18'], ['day', 31, '29'],
                  ['month', 12, '12'], ['year', 9999, '2026']]);
              // like an app that takes 00:00 as no time: a moment after the field shows 00:00, it draws it again
              // as 00:00, so minutes typed in between are lost
              field('midnight_reset', [['hour', 23, '09'], ['minute', 59, '00']]);
              // like an app that moves the focus back to the minutes whenever the time changes, so a digit typed
              // after the hour's first one goes to the minutes
              field('focus_back', [['hour', 23, '--'], ['minute', 59, '--']]);
              field('digits_ignored', [['hour', 23, '--'], ['minute', 59, '48']], false);
              field('late_set', [['hour', 23, '09'], ['minute', 59, '17']]);
              // like an app that redraws the field after every key: a key less than 100 ms after the last one is lost
              field('slow_app', [['hour', 23, '09'], ['minute', 59, '17']]);
              let lastKey = 0;
              document.getElementById('slow_app').addEventListener('keydown', e => {
                if (performance.now() - lastKey < 100) {
                  e.stopImmediatePropagation();
                  e.preventDefault();
                  return;
                }
                lastKey = performance.now();
              }, true);
              const back = document.getElementById('focus_back');
              let committed = back.innerText;
              back.addEventListener('keydown', () => {
                const shown = back.innerText;
                if (!shown.includes('-') && shown !== committed) {
                  committed = shown;
                  back.querySelector('[data-type=minute]').focus();
                }
              });
              const reset = document.getElementById('midnight_reset');
              reset.addEventListener('keydown', () => {
                const parts = [...reset.querySelectorAll('[data-type]')];
                if (parts.every(p => p.textContent === '00')) {
                  setTimeout(() => parts.forEach(p => p.textContent = '00'), 1000);
                }
              });
            </script>""";

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private DateTimeFields fields;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        window = browser.newPage();
        window.setContent(PAGE);
        fields = new DateTimeFields(window);
    }

    @AfterMethod(alwaysRun = true)
    public void closePage() {
        window.close();
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    private String shown(String groupId) {
        return fields.group(groupId).innerText().strip();
    }

    @Test
    public void entersTheTimeInItsOwnGroupOnly() {
        fields.enterTime("start_time", "17:02");
        assertEquals(shown("start_time"), "17 02");
        assertEquals(shown("end_time"), "-- --");
    }

    @Test
    public void entersATimeInAnEmptyField() {
        fields.enterTime("end_time", "00:59");
        assertEquals(shown("end_time"), "00 59");
    }

    @Test
    public void entersAnHourOfZeroInAFieldThatResetsAtMidnight() {
        fields.enterTime("midnight_reset", "00:25");   // hour first would show 00:00 for a moment
        window.waitForTimeout(1500);   // longer than the app takes to draw the field again
        assertEquals(shown("midnight_reset"), "00 25");
    }

    @Test
    public void typesAgainWhatWasLostWhenTheAppMovesTheFocusBackToTheMinutes() {
        fields.enterTime("focus_back", "10:35");   // the hour's 0 first went to the minutes
        assertEquals(shown("focus_back"), "10 35");
    }

    @Test
    public void usesTheArrowKeysWhenThePartsIgnoreTypedDigits() {
        fields.enterTime("digits_ignored", "17:02");   // the hour starts empty, the minutes at 48
        assertEquals(shown("digits_ignored"), "17 02");
    }

    @Test
    public void waitsUntilTheAppHasSetTheFieldBeforeTyping() {
        window.evaluate("""
                () => {   // like an app that sets the field twice, a little after a switch changed
                  const [hour, minute] = document.querySelectorAll('#late_set [data-type]');
                  setTimeout(() => { hour.textContent = '01'; minute.textContent = '17'; }, 300);
                  setTimeout(() => minute.textContent = '18', 700);
                }""");
        fields.waitUntilSettled("late_set").enterTime("late_set", "12:48");
        window.waitForTimeout(500);
        assertEquals(shown("late_set"), "12 48");
    }

    @Test
    public void failsWhenTheFieldKeepsChanging() {
        window.evaluate("""
                () => {
                  const minute = document.querySelector('#late_set [data-type=minute]');
                  let n = 0;
                  setInterval(() => minute.textContent = String(n++ % 60).padStart(2, '0'), 200);
                }""");
        AssertionError error = expectThrows(AssertionError.class, () -> fields.waitUntilSettled("late_set", 1500));
        assertTrue(error.getMessage().contains("kept changing"), error.getMessage());
    }

    @Test
    public void pausesBetweenKeysForAFieldThatLosesFastKeys() {
        fields.enterTime("slow_app", "13:06");
        assertEquals(shown("slow_app"), "13 06");
    }

    @Test
    public void losesKeysWithoutThePause() {
        System.setProperty("ui.waits.keyDelayMs", "0");
        PlaywrightAssertions.setDefaultAssertionTimeout(500);
        try {
            expectThrows(AssertionError.class, () -> fields.enterTime("slow_app", "13:06"));
        } finally {
            System.clearProperty("ui.waits.keyDelayMs");
            PlaywrightAssertions.setDefaultAssertionTimeout(5000);   // Playwright's default
        }
    }

    @Test
    public void entersTheDateWhateverOrderTheFieldShows() {
        fields.enterDate("start_date", "16/12/2025");
        assertEquals(shown("start_date"), "12 16 2025");
    }

    @Test
    public void entersTimeAndDateInOneFieldByTheIdOfAnElementAroundItsGroup() {
        fields.waitUntilSettled("start-time-input").enterTime("start-time-input", "17:02");
        fields.enterDate("start-time-input", "05/01/2027");
        assertEquals(shown("react-aria1-:r0:"), "17 02 05 01 2027");
    }

    @Test
    public void entersTimeAndDateInAFieldGivenAsALocator() {
        Locator field = window.locator(".start-time-field");
        fields.waitUntilSettled(field).enterTime(field, "17:02");
        fields.enterDate(field, "05/01/2027");
        assertEquals(shown("react-aria2-:r4p:"), "17 02 05 01 2027");
        assertEquals(shown("react-aria1-:r0:"), "11 28 28 12 2026");
    }

    @Test
    public void takesAPageObjectsHealingLocatorToo() {
        Locator field = HealingPage.of(window, new Healer(), "TestPage").locator(".start-time-field");
        fields.waitUntilSettled(field).enterTime(field, "17:02");
        assertEquals(shown("react-aria2-:r4p:"), "17 02 29 12 2026");
    }

    @Test
    public void entersTheLeapDay() {
        fields.enterDate("start_date", "29/02/2024");
        assertEquals(shown("start_date"), "02 29 2024");
    }

    @Test
    public void failsWhenTheFieldDoesNotTakeTheHour() {
        PlaywrightAssertions.setDefaultAssertionTimeout(500);
        try {
            expectThrows(AssertionError.class, () -> fields.enterTime("twelve_hour", "17:02"));
        } finally {
            PlaywrightAssertions.setDefaultAssertionTimeout(5000);   // Playwright's default
        }
    }

    @Test
    public void refusesAValueThatDoesNotExist() {
        expectThrows(DateTimeParseException.class, () -> fields.enterDate("start_date", "31/02/2025"));
        expectThrows(DateTimeParseException.class, () -> fields.enterTime("start_time", "9:5"));
    }
}
