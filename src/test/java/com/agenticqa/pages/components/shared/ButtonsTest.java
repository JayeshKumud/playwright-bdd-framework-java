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
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * {@link Buttons#goBack} on a Back button with text and on one with only an icon, and
 * {@link Buttons#rightClickAndSelect} on a button in a grid cell. No application needed.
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

    private static final String RIGHT_CLICK_PAGE = """
            <div class="ag-row">
              <div class="ag-cell"><button>Value A</button></div>
              <div class="ag-cell"><button>Value B</button></div>
            </div>
            <div id="menu" class="ag-menu" style="display:none">
              <div class="ag-menu-option"><span class="ag-menu-option-text">Option 1</span></div>
              <div class="ag-menu-option"><span class="ag-menu-option-text">Option 10</span></div>
              <div class="ag-menu-option"><span class="ag-menu-option-text">Option 2</span></div>
              <div class="ag-menu-option"><span class="ag-menu-option-text">Delete</span></div>
            </div>
            <div id="picked"></div>
            <script>
              const menu = document.getElementById('menu');
              let target = '';
              document.querySelectorAll('button').forEach(b => b.addEventListener('contextmenu', e => {
                e.preventDefault();
                target = b.innerText;
                menu.style.display = 'block';
              }));
              document.querySelectorAll('.ag-menu-option').forEach(o => o.addEventListener('click', () => {
                document.getElementById('picked').innerText = target + ': ' + o.innerText.trim();
                menu.style.display = 'none';
              }));
              document.addEventListener('keydown', e => { if (e.key === 'Escape') menu.style.display = 'none'; });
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

    @Test
    public void rightClickAndSelectPicksTheOptionWithExactlyThatText() {
        try (Page window = browser.newPage()) {
            window.setContent(RIGHT_CLICK_PAGE);
            new Buttons(window, healer()).rightClickAndSelect("Value B", "Option 1");
            assertEquals(window.innerText("#picked"), "Value B: Option 1");
        }
    }

    @Test
    public void rightClickAndSelectFailsNamingTheOptionsAndClosesTheList() {
        try (Page window = browser.newPage()) {
            window.setContent(RIGHT_CLICK_PAGE);
            AssertionError error = expectThrows(AssertionError.class,
                    () -> new Buttons(window, healer()).rightClickAndSelect("Value A", "Option 3"));
            assertTrue(error.getMessage().contains(
                    "the list has no option 'Option 3'. It shows: [Option 1, Option 10, Option 2, Delete]"), error.getMessage());
            assertFalse(window.locator("#menu").isVisible());
        }
    }

    @Test
    public void rightClickAndSelectTakesAStandardOption() {
        try (Page window = browser.newPage()) {
            window.setContent(RIGHT_CLICK_PAGE);
            new Buttons(window, healer()).rightClickAndSelect("Value A", ContextMenuOption.DELETE);
            assertEquals(window.innerText("#picked"), "Value A: Delete");
        }
    }

    private static Healer healer() {
        return new Healer(FingerprintStore.separate("target/healing/test-fingerprints-" + System.nanoTime() + ".json"));
    }
}
