package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

/** {@link Buttons#goBack} on a Back button with text and on one with only an icon. No application needed. */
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
            Healer healer = new Healer(FingerprintStore.separate(
                    "target/healing/test-fingerprints-" + System.nanoTime() + ".json"));
            new Buttons(window, healer).goBack();
            assertEquals(window.textContent("h1"), "List");
            assertEquals(window.locator(".spinner").count(), 0, "loading indicators left");
        }
    }
}
