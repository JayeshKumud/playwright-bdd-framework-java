package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link Dropdowns#select}: an option that is there, a list that closes too soon, an option that is not there. */
public class DropdownsTest {

    /**
     * A dropdown menu whose open list sits in a wrapper covering the page, like the app's: while it is open the menu
     * button cannot be clicked. {@code closeFirst} makes the list close right after its first opening.
     */
    private static final String MENU = """
            <title>Home</title>
            <style>.dropdown-menu-wrapper { position: fixed; inset: 0; }</style>
            <p id="picked"></p>
            <button data-testid="dropdown-menu-button" onclick="openMenu()">Menu</button>
            <div id="wrapper"></div>
            <script>
              let opened = 0;
              function openMenu() {
                opened++;
                document.getElementById('wrapper').innerHTML = `<div class="dropdown-menu-wrapper">
                  <ul aria-label="Dropdown Menu">
                    <li role="option" onclick="pick('Item A')"><span>Item A</span></li>
                    <li role="option" onclick="pick('Item B')"><span>Item B</span></li>
                  </ul></div>`;
                document.addEventListener('keydown', e => { if (e.key === 'Escape') closeMenu(); }, { once: true });
                if (window.closeFirst && opened === 1) closeMenu();
              }
              function closeMenu() { document.getElementById('wrapper').innerHTML = ''; }
              function pick(text) { document.getElementById('picked').textContent = text; closeMenu(); }
            </script>
            """;

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private Dropdowns dropdowns;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        window = browser.newPage();
        window.setContent(MENU);
        Healer healer = new Healer(FingerprintStore.separate(
                "target/healing/test-fingerprints-" + System.nanoTime() + ".json"));
        dropdowns = new Dropdowns(window, healer);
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
    public void selectsAnOption() {
        dropdowns.select("Item B");
        assertEquals(window.textContent("#picked"), "Item B");
    }

    @Test
    public void reopensTheMenuOnceWhenTheListClosedByItself() {
        window.evaluate("window.closeFirst = true");
        dropdowns.select("Item A");
        assertEquals(window.textContent("#picked"), "Item A");
        assertEquals(window.evaluate("opened"), 2);
    }

    @Test
    public void failsAtOnceWhenTheOptionIsNotThereAndClosesTheMenu() {
        long start = System.currentTimeMillis();
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.select("Item C"));
        assertEquals(missing.getMessage(), "The dropdown menu has no option 'Item C'. Options: [Item A, Item B]");
        assertTrue(System.currentTimeMillis() - start < 15_000, "no long retries");
        assertFalse(dropdowns.menuList().isVisible(), "the menu was closed");
        dropdowns.select("Item A");   // the menu button can be clicked again
        assertEquals(window.textContent("#picked"), "Item A");
    }
}
