package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.TimeoutError;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * {@link Buttons#goBack} on a Back button with text and on one with only an icon, and
 * {@link Buttons#clickAndWaitForClose}. No application needed.
 */
public class ButtonsTest {

    /** The button shows the list again after a loading indicator; the other button's name only starts with Back. */
    private static final String PAGE = """
            <h1>Details</h1>
            <button>Back to top</button>
            %s
            <script>
              function list() {
                document.body.innerHTML = '<h1>List</h1><div class="spinner">Loading</div>';
                setTimeout(() => document.querySelector('.spinner').remove(), 300);
              }
            </script>""";

    private Playwright playwright;
    private Browser browser;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @DataProvider
    public Object[][] backButtons() {
        return new Object[][] {
                {"<button onclick='list()'>Back</button>"},
                {"<button onclick='list()' aria-label='Back'><svg width='9' height='9'></svg></button>"}};
    }

    @Test(dataProvider = "backButtons")
    public void goesBackAndWaitsUntilLoaded(String button) {
        try (Page window = browser.newPage()) {
            window.setContent(PAGE.formatted(button));
            buttons(window).goBack();
            assertEquals(window.textContent("h1"), "List");
            assertEquals(window.locator(".spinner").count(), 0, "loading indicators left");
        }
    }

    @DataProvider
    public Object[][] closingClicks() {
        return new Object[][] {{"window.close()"}, {"setTimeout(() => window.close(), 500)"}};
    }

    @Test(dataProvider = "closingClicks")
    public void waitsUntilTheClickHasClosedTheWindow(String onClick) {
        try (Page window = browser.newPage()) {
            Page popup = popupWithSend(window, onClick);
            buttons(popup).clickAndWaitForClose("Send");
            assertTrue(popup.isClosed());
        }
    }

    @Test
    public void failsWhenTheWindowStaysOpenAfterTheClick() {
        try (Page window = browser.newPage()) {
            Page popup = popupWithSend(window, "document.title = 'Clicked'");
            popup.setDefaultTimeout(2000);
            expectThrows(TimeoutError.class, () -> buttons(popup).clickAndWaitForClose("Send"));
            assertEquals(popup.title(), "Clicked");
        }
    }

    private static Page popupWithSend(Page window, String onClick) {
        Page popup = window.waitForPopup(() -> window.evaluate("() => { window.open('about:blank'); }"));
        popup.setContent("<button type='button' data-testid='button' onclick=\"" + onClick + "\"><div>Send</div></button>");
        return popup;
    }

    private static Buttons buttons(Page window) {
        return new Buttons(window, new Healer(FingerprintStore.separate(
                "target/healing/test-fingerprints-" + System.nanoTime() + ".json")));
    }
}
