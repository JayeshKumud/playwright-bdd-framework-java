package com.agenticqa.pages.femodule;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link HomePage#selectRole} on a page with a role grid and a notifications grid. No application needed. */
public class HomePageRoleTest {

    /** Each Select button shows its role's button, like the app after a role is selected. */
    private static final String PAGE = """
            <title>Open Platform</title>
            <div id="selected"></div>
            %s
            %s
            <script>
              function select(role) {
                document.getElementById('selected').innerHTML +=
                  `<button type="button" data-testid="button"><div>${role}</div></button>`;
              }
            </script>""".formatted(
            grid("Severity", "", "High", "Low"),
            grid("Role", "<button onclick=\"select('%s')\">Select</button>", "COE", "COE2", "NBE"));

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private HomePage home;

    /** A grid with the values in its first column and, in a pinned part of the row, {@code action} for each. */
    private static String grid(String header, String action, String... values) {
        StringBuilder rows = new StringBuilder();
        StringBuilder pinned = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            rows.append("<div class='ag-row' row-index='%d'><div class='ag-cell' col-id='c1'>%s</div></div>"
                    .formatted(i, values[i]));
            pinned.append("<div class='ag-row' row-index='%d'><div class='ag-cell' col-id='c2'>%s</div></div>"
                    .formatted(i, action.replace("%s", values[i])));
        }
        return """
                <div class="ag-root-wrapper">
                  <div class="ag-header"><div class="ag-header-cell" col-id="c1">
                    <span class="ag-header-cell-text">%s</span></div></div>
                  <div class="ag-center-cols-container">%s</div>
                  <div class="ag-pinned-right-cols-container">%s</div>
                </div>""".formatted(header, rows, pinned);
    }

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        if (window != null) window.close();
        window = browser.newPage();
        window.setContent(PAGE);
        home = new HomePage(window, new Healer(FingerprintStore.separate(
                "target/healing/test-fingerprints-" + System.nanoTime() + ".json")));
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @Test
    public void clicksSelectInTheRowOfExactlyThisRole() {
        home.selectRole("COE");
        assertEquals(window.locator("#selected").innerText().strip(), "COE");
    }

    @Test
    public void failsClearlyWhenTheGridHasNoSuchRole() {
        AssertionError error = expectThrows(AssertionError.class, () -> home.selectRole("ABC"));
        assertTrue(error.getMessage().startsWith("'ABC' was not shown in the grid column 'Role'"), error.getMessage());
    }
}
