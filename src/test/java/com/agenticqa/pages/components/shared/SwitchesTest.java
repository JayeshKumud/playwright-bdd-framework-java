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

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link Switches} on switches built like React Aria's: hidden input, data-selected="true" only while on. */
public class SwitchesTest {

    /**
     * "wrapped": the data-testid on a div around the label, like the app's "Dynamic start time" (on).
     * "label": the data-testid on the label itself, React Aria's own markup (off). Each counts its clicks.
     */
    private static final String PAGE = """
            <div data-testid="wrapped" data-selected="true">
              <label data-selected="true">
                <span style="clip: rect(0 0 0 0); position: absolute; width: 1px; height: 1px; overflow: hidden">
                  <input type="checkbox" role="switch" checked></span>
                <span>Dynamic start time</span>
              </label>
            </div>
            <label data-testid="label">
              <span style="clip: rect(0 0 0 0); position: absolute; width: 1px; height: 1px; overflow: hidden">
                <input type="checkbox" role="switch"></span>
              <span>Show grid</span>
            </label>
            <script>
              window.clicks = {};
              for (const toggle of document.querySelectorAll('[data-testid]')) {
                const id = toggle.dataset.testid;
                window.clicks[id] = 0;
                toggle.querySelector('input').addEventListener('change', e => {
                  window.clicks[id]++;
                  for (const el of new Set([toggle, toggle.querySelector('label') ?? toggle])) {
                    if (e.target.checked) el.setAttribute('data-selected', 'true');
                    else el.removeAttribute('data-selected');
                  }
                });
              }
            </script>""";

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private Switches switches;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        PlaywrightAssertions.setDefaultAssertionTimeout(2000);
        window = browser.newPage();
        window.setDefaultTimeout(2000);
        window.setContent(PAGE);
        switches = new Switches(window);
    }

    @AfterMethod(alwaysRun = true)
    public void closePage() {
        window.close();
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        PlaywrightAssertions.setDefaultAssertionTimeout(5000);
        browser.close();
        playwright.close();
    }

    @Test
    public void turnsOffASwitchWhoseLabelIsInside() {
        assertTrue(switches.isOn("wrapped"));
        switches.turnOff("wrapped");
        assertFalse(switches.isOn("wrapped"));
        assertEquals(clicks("wrapped"), 1);
    }

    @Test
    public void turnsOnASwitchThatIsTheLabel() {
        assertFalse(switches.isOn("label"));
        switches.turnOn("label");
        assertTrue(switches.isOn("label"));
        assertEquals(clicks("label"), 1);
    }

    @Test
    public void clicksNothingWhenTheSwitchIsAlreadyInThatState() {
        switches.turnOn("wrapped").turnOff("label");
        assertEquals(clicks("wrapped"), 0);
        assertEquals(clicks("label"), 0);
    }

    @Test
    public void turnsASwitchOffAndOnAgain() {
        switches.turnOff("wrapped").turnOn("wrapped");
        assertTrue(switches.isOn("wrapped"));
        assertEquals(clicks("wrapped"), 2);
    }

    @Test
    public void waitsForASwitchThatAppearsAndIsEnabledLater() {
        window.evaluate("""
                () => { const toggle = document.querySelector('[data-testid=wrapped]');
                        const input = toggle.querySelector('input');
                        input.disabled = true;
                        toggle.remove();
                        setTimeout(() => document.body.append(toggle), 400);
                        setTimeout(() => { input.disabled = false; }, 900); }""");
        switches.waitUntilReady("wrapped");
        assertTrue(window.locator("[data-testid=wrapped] input").isEnabled());
        switches.turnOff("wrapped");
        assertFalse(switches.isOn("wrapped"));
    }

    @Test
    public void turnsASlowSwitchOnAndOffWithItsOwnWait() {
        window.evaluate("""
                () => { const toggle = document.querySelector('[data-testid=label]');
                        toggle.remove();
                        setTimeout(() => document.body.append(toggle), 3000); }""");   // longer than the usual 2 s
        switches.turnOn("label", 10_000);
        assertTrue(switches.isOn("label"));
        switches.turnOff("label", 10_000);
        assertFalse(switches.isOn("label"));
    }

    @Test
    public void saysTheSwitchStaysDisabledOrIsNotShown() {
        window.evaluate("() => { document.querySelector('[data-testid=wrapped] input').disabled = true; }");
        String disabled = expectThrows(AssertionError.class, () -> switches.waitUntilReady("wrapped", 500)).getMessage();
        assertTrue(disabled.startsWith("Expected the switch 'wrapped' to be enabled"), disabled);
        String missing = expectThrows(AssertionError.class, () -> switches.waitUntilReady("missing", 500)).getMessage();
        assertTrue(missing.startsWith("Expected the switch 'missing' to be shown within 500 ms"), missing);
    }

    @Test
    public void failsForASwitchThatIsNotThere() {
        expectThrows(RuntimeException.class, () -> switches.turnOff("missing"));
    }

    /** How often the switch changed. */
    private int clicks(String testId) {
        return ((Number) window.evaluate("id => window.clicks[id]", testId)).intValue();
    }
}
