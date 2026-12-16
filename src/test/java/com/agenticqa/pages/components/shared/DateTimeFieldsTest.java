package com.agenticqa.pages.components.shared;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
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
import static org.testng.Assert.expectThrows;

/** {@link DateTimeFields} on fields that take typed digits like the app's: "1" shows 01, then "7" shows 17. */
public class DateTimeFieldsTest {

    /** Fields whose parts replace their value as digits are typed, and move on to the next part when complete. */
    private static final String PAGE = """
            <div id="start_time" role="group"></div>
            <div id="end_time" role="group"></div>
            <div id="twelve_hour" role="group"></div>
            <div id="start_date" role="group"></div>
            <script>
              // parts: [type, highest value, value shown at first]
              function field(id, parts) {
                const group = document.getElementById(id);
                for (const [type, max, value] of parts) {
                  const part = document.createElement('span');
                  part.tabIndex = 0;
                  part.dataset.type = type;
                  part.textContent = value;
                  const length = String(max).length;
                  const highest = () => {
                    if (type !== 'day') return max;
                    const of = t => Number(group.querySelector(`[data-type=${t}]`).textContent);
                    return new Date(of('year'), of('month'), 0).getDate();
                  };
                  let typed = '';
                  part.addEventListener('focus', () => typed = '');
                  part.addEventListener('keydown', e => {
                    if (!/^[0-9]$/.test(e.key)) return;
                    typed = Number(typed + e.key) > highest() ? e.key : typed + e.key;
                    part.textContent = typed.padStart(length, '0');
                    if (typed.length === length) part.nextElementSibling?.focus();
                  });
                  group.append(part, ' ');
                }
              }
              field('start_time', [['hour', 23, '09'], ['minute', 59, '17']]);
              field('end_time', [['hour', 23, '--'], ['minute', 59, '--']]);
              field('twelve_hour', [['hour', 12, '09'], ['minute', 59, '00']]);
              field('start_date', [['month', 12, '01'], ['day', 31, '31'], ['year', 9999, '2023']]);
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
    public void entersTheDateWhateverOrderTheFieldShows() {
        fields.enterDate("start_date", "16/12/2025");
        assertEquals(shown("start_date"), "12 16 2025");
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
