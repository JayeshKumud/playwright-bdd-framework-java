package com.agenticqa.library.ui;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link UiAssertions#assertEnabled} on buttons that are enabled, enabled later, disabled or not shown. */
public class UiAssertionsTest {

    private static final String PAGE = """
            <button id="ready">Ready</button>
            <button id="later" disabled>Later</button>
            <button id="never" disabled>Never</button>
            <button id="aria" aria-disabled="true">Aria</button>
            <button id="hidden" style="display: none">Hidden</button>
            <script>setTimeout(() => document.getElementById('later').disabled = false, 700);</script>""";

    private Playwright playwright;
    private Browser browser;
    private Page window;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        window = browser.newPage();
        window.setContent(PAGE);
    }

    @AfterMethod(alwaysRun = true)
    public void closePage() {
        window.close();
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @Test
    public void passesForAnEnabledElement() {
        UiAssertions.assertEnabled(window.locator("#ready"), "the Ready button");
    }

    @Test
    public void waitsUntilTheElementIsEnabled() {
        assertTrue(window.locator("#later").isDisabled());
        UiAssertions.assertEnabled(window.locator("#later"), "the Later button", 5_000);
        assertTrue(window.locator("#later").isEnabled());
    }

    @Test
    public void takesAPageObjectsHealingLocator() {
        Page healing = HealingPage.of(window, new Healer(), this);
        UiAssertions.assertEnabled(healing.locator("#later"), "the Later button", 5_000);
    }

    @Test
    public void saysTheElementStaysDisabled() {
        String message = failure("#never", "the Never button");
        assertTrue(message.startsWith("Expected the Never button to be enabled within 500 ms, but it is shown and still"
                + " disabled"), message);
    }

    @Test
    public void anAriaDisabledButtonIsDisabled() {
        assertTrue(failure("#aria", "the Aria button").contains("still disabled"));
    }

    @Test
    public void saysTheElementIsNotShown() {
        String message = failure("#hidden", "the Hidden button");
        assertTrue(message.startsWith("Expected the Hidden button to be shown within 500 ms"), message);
    }

    /** The message assertEnabled fails with after waiting 500 ms. */
    private String failure(String selector, String what) {
        return expectThrows(AssertionError.class,
                () -> UiAssertions.assertEnabled(window.locator(selector), what, 500)).getMessage();
    }
}
