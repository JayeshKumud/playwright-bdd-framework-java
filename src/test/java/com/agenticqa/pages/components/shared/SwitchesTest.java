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

    /** The data-testid on an element around the switch, which itself never says whether the switch is on. */
    private static final String WRAPPERS = """
            <div id="instructions-toggle-wrapper" data-testid="wrapper">
              <label>Instructions</label>
              <label class="switch"><span style="position: absolute; clip: rect(0 0 0 0)">
                <input type="checkbox" role="switch"></span><span>Send</span></label>
            </div>
            <div data-testid="button-wrapper"><button aria-pressed="false"
              onclick="this.setAttribute('aria-pressed', this.getAttribute('aria-pressed') !== 'true')">Bold</button></div>
            <div data-testid="stuck"><label><input type="checkbox" onclick="event.preventDefault()">Stuck</label></div>""";

    /**
     * Switches without a data-testid, found by their text, the state only in the hidden input. The app ignores clicks
     * for the first {@code window.busyMs} ms. "Item B" opens a dialog and stays off; "Item C" never reacts.
     */
    private static final String LABELLED = """
            <div data-v2="switch"><label class="react-aria-SwitchButton">
              <span style="position: absolute; clip: rect(0 0 0 0)"><input type="checkbox" role="switch"></span>
              <span data-slot="container"><span data-slot="label">Item A</span></span></label></div>
            <div data-v2="switch"><label class="react-aria-SwitchButton">
              <span style="position: absolute; clip: rect(0 0 0 0)"><input type="checkbox" role="switch"></span>
              <span data-slot="container"><span data-slot="label">Item B</span></span></label></div>
            <div data-v2="switch"><label class="react-aria-SwitchButton">
              <span style="position: absolute; clip: rect(0 0 0 0)"><input type="checkbox" role="switch"></span>
              <span data-slot="container"><span data-slot="label">Item C</span></span></label></div>
            <div data-v2="switch"><label class="react-aria-SwitchButton">
              <span style="position: absolute; clip: rect(0 0 0 0)"><input type="checkbox" role="switch"></span>
              <span data-slot="container"><span data-slot="label">Item A (new)</span></span></label></div>
            <div id="dialogs"></div>
            <script>
              window.busyMs = 0;
              window.clicks = 0;
              const start = performance.now();
              for (const input of document.querySelectorAll('input')) {
                const text = input.closest('label').innerText.trim();
                input.addEventListener('click', e => {
                  window.clicks++;
                  if (text === 'Item C' || performance.now() - start < window.busyMs) return e.preventDefault();
                  if (text !== 'Item B') return;
                  e.preventDefault();
                  document.getElementById('dialogs').innerHTML =
                      '<div role="dialog" data-slot="dialog"><h1>Title A</h1></div>';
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
    public void readsTheStateOfASwitchInsideAWrapper() {
        window.setContent(WRAPPERS);
        for (String testId : new String[] {"wrapper", "button-wrapper"}) {
            assertFalse(switches.isOn(testId), testId);
            assertTrue(switches.turnOn(testId).isOn(testId), testId);
            assertTrue(switches.turnOn(testId).isOn(testId), testId + " stays on");
            assertFalse(switches.turnOff(testId).isOn(testId), testId);
        }
    }

    @Test
    public void saysTheSwitchDidNotChange() {
        window.setContent(WRAPPERS);
        AssertionError stuck = expectThrows(AssertionError.class, () -> switches.turnOn("stuck"));
        assertEquals(stuck.getMessage(), "Expected the switch 'stuck' to be on, but it is still off");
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

    @Test
    public void turnsASwitchOnAndOffByItsWholeLabel() {
        window.setContent(LABELLED);
        switches.turnOnByLabel("Item A");
        assertTrue(switches.isOnByLabel("Item A"));
        assertFalse(switches.isOnByLabel("Item A (new)"));
        switches.turnOnByLabel("Item A");    // on already
        switches.turnOffByLabel("Item A");
        assertFalse(switches.isOnByLabel("Item A"));
        assertEquals(window.evaluate("window.clicks"), 2);
    }

    @Test
    public void clicksASwitchAgainWhenTheAppWasNotReadyForTheFirstClick() {
        window.setContent(LABELLED);
        window.evaluate("window.busyMs = 2500");
        switches.turnOnByLabel("Item A");
        assertTrue(switches.isOnByLabel("Item A"));
        assertEquals(window.evaluate("window.clicks"), 2);
    }

    @Test
    public void aSwitchThatOpensADialogIsClickedOnce() {
        window.setContent(LABELLED);
        switches.turnOnByLabel("Item B");
        new Dialog(window).waitUntilOpen().verifyTitle("Title A");
        assertEquals(window.evaluate("window.clicks"), 1);
    }

    @Test
    public void saysASwitchReactsToNoClickAlsoInsideAnOpenDialog() {
        window.setContent(LABELLED);
        window.evaluate("""
                () => { const dialog = document.createElement('div');
                        dialog.setAttribute('role', 'dialog');
                        dialog.dataset.slot = 'dialog';
                        dialog.append(...document.querySelectorAll('[data-v2=switch]'));
                        document.body.append(dialog); }""");
        AssertionError stuck = expectThrows(AssertionError.class, () -> switches.turnOnByLabel("Item C"));
        assertEquals(stuck.getMessage(), "Expected the switch 'Item C' to be on or to open a dialog, but 3 clicks did"
                + " neither");
        assertEquals(window.evaluate("window.clicks"), 3);
    }

    /** How often the switch changed. */
    private int clicks(String testId) {
        return ((Number) window.evaluate("id => window.clicks[id]", testId)).intValue();
    }
}
