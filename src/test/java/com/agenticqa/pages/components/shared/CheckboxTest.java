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
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link Checkbox} on checkboxes built like the app's React Aria ones: hidden input, visible indicator and label. */
public class CheckboxTest {

    /** "Item A" (not ticked), "Item A plus" (ticked) and "Item's B" (disabled). Each counts its changes. */
    private static final String PAGE = """
            <style>.hidden { border: 0; clip: rect(0 0 0 0); clip-path: inset(50%); height: 1px; margin: -1px;
              overflow: hidden; padding: 0; position: absolute; width: 1px; white-space: nowrap; }</style>
            <div class="footer-checkbox-group"></div>
            <script>
              window.changes = {};
              for (const [text, state] of [['Item A', ''], ['Item A plus', 'checked'], ["Item's B", 'disabled']]) {
                const field = document.createElement('div');
                field.innerHTML = `
                  <div data-v2="checkbox" data-field data-size="large" data-full-width="true" data-rac>
                    <label data-slot="control" data-react-aria-pressable="true" data-rac>
                      <span class="hidden"><input type="checkbox" ${state}></span>
                      <span data-slot="indicator" aria-hidden="true"><svg width="24" height="24"></svg></span>
                      <span data-slot="label">${text}</span>
                    </label>
                  </div>`;
                document.querySelector('.footer-checkbox-group').append(field);
                window.changes[text] = 0;
                field.querySelector('input').addEventListener('change', () => window.changes[text]++);
              }
            </script>""";

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private Checkbox checkbox;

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
        checkbox = new Checkbox(window);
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
    public void ticksACheckboxByItsWholeLabel() {
        assertFalse(checkbox.isChecked("Item A"));
        checkbox.check("Item A");
        assertTrue(checkbox.isChecked("Item A"));
        assertEquals(changes("Item A"), 1);
        assertEquals(changes("Item A plus"), 0);
    }

    @Test
    public void unticksACheckboxAndTicksItAgain() {
        checkbox.uncheck("Item A plus");
        assertFalse(checkbox.isChecked("Item A plus"));
        checkbox.check("Item A plus");
        assertTrue(checkbox.isChecked("Item A plus"));
        assertEquals(changes("Item A plus"), 2);
    }

    @Test
    public void clicksNothingWhenTheCheckboxIsAlreadyInThatState() {
        checkbox.check("Item A plus").uncheck("Item A");
        assertEquals(changes("Item A plus"), 0);
        assertEquals(changes("Item A"), 0);
    }

    @Test
    public void readsALabelWithAnApostrophe() {
        assertFalse(checkbox.isChecked("Item's B"));
    }

    @Test
    public void failsForACheckboxThatIsDisabledOrNotThere() {
        expectThrows(RuntimeException.class, () -> checkbox.check("Item's B"));
        expectThrows(RuntimeException.class, () -> checkbox.check("Item"));
    }

    /** How often the checkbox changed. */
    private int changes(String label) {
        return ((Number) window.evaluate("label => window.changes[label]", label)).intValue();
    }

    /** The other kind: a container with role checkbox around a label; INPUT_STYLE is how its input is hidden. */
    private static final String CONTAINERS = """
            <style>label { position: relative; display: flex; } .checkbox-input { INPUT_STYLE }</style>
            <div id="first"></div><div id="second"></div>
            <script>
              for (const [id, text] of [['first', 'Item A'], ['second', 'Item A plus']]) {
                document.getElementById(id).innerHTML = `
                  <div class="checkbox-container false" tabindex="0" data-testid="checkbox" role="checkbox"
                       aria-checked="false"><div><label for="${id}-checkbox">
                    <input class="checkbox-input false" type="checkbox" name="checkbox" id="${id}-checkbox" value="value">
                    <span class="checkbox_icon"><svg width="16" height="16"></svg></span>
                    <span class="checkbox_text">${text}</span>
                  </label></div></div>`;
              }
            </script>""";

    @DataProvider
    public Object[][] inputStyles() {
        return new Object[][] {{"display: none;"},
                {"position: absolute; inset: 0; width: 100%; height: 100%; margin: 0; opacity: 0; z-index: 1;"}};
    }

    @Test(dataProvider = "inputStyles")
    public void ticksUnticksAndVerifiesTheContainerKind(String inputStyle) {
        window.setContent(CONTAINERS.replace("INPUT_STYLE", inputStyle));
        checkbox.verifyUnchecked("Item A").check("Item A").check("Item A").verifyChecked("Item A");
        checkbox.verifyUnchecked("Item A plus");
        checkbox.uncheck("Item A").verifyUnchecked("Item A");
        assertEquals(checkbox.byLabel("Item A").getAttribute("id"), "first-checkbox");
    }

    @Test
    public void byLabelIsTheInputItselfAndCanBeTickedWhenItLiesOverTheText() {
        window.setContent(CONTAINERS.replace("INPUT_STYLE", (String) inputStyles()[1][0]));
        checkbox.byLabel("Item A").check();
        checkbox.verifyChecked("Item A").verifyUnchecked("Item A plus");
    }

    @Test
    public void verifyFailsOnTheOtherStateAndOnAMissingCheckboxWithoutClicking() {
        expectThrows(AssertionError.class, () -> checkbox.verifyChecked("Item A"));
        expectThrows(AssertionError.class, () -> checkbox.verifyUnchecked("Item A plus"));
        expectThrows(AssertionError.class, () -> checkbox.verifyChecked("Item"));
        expectThrows(AssertionError.class, () -> checkbox.verifyUnchecked("Item"));
        assertEquals(window.evaluate("window.changes['Item A'] + window.changes['Item A plus']"), 0);
    }
}
