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
import static org.testng.Assert.expectThrows;

/** {@link Dialog} on a dialog built like the app's, over a page that has a Cancel button of its own. */
public class DialogTest {

    private static final String PAGE = """
            <h1>Page title</h1><p>Page text</p>
            <button onclick="window.clicked = 'page Cancel'">Cancel</button>
            <div role="dialog" data-slot="dialog" style="position: fixed; inset: 0; background: white">
              <h1>Title A</h1>
              <p>Text A
                 goes on</p><p>Second text</p>
              <button>Cancel</button><button>Continue</button><button disabled>Continue later</button>
            </div>
            <script>
              const dialog = document.querySelector('[role=dialog]');
              dialog.addEventListener('click', e => {
                if (e.target.tagName !== 'BUTTON') return;
                window.clicked = 'dialog ' + e.target.textContent;
                setTimeout(() => dialog.remove(), 300);
              });
            </script>""";

    /** The app's own structure: the buttons have a data-testid, and texts other than Continue and Cancel. */
    private static final String WITH_TEST_IDS = """
            <section role="dialog" data-slot="dialog" tabindex="-1">
              <header data-slot="header"><h1>Title B</h1><p>Text B</p></header>
              <footer data-slot="actions">
                <button data-testid="confirm-item-modal-cancel-button" type="button">No, go back</button>
                <button data-testid="confirm-item-modal-continue-button" type="button">Yes, send</button>
              </footer></section>
            <script>
              document.querySelector('footer').addEventListener('click', e => { window.clicked = e.target.textContent; });
            </script>""";

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private Dialog dialog;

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
        dialog = new Dialog(window);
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
    public void checksTheTitleAndTextAndContinues() {
        dialog.verifyTitle("Title A").verifyText("Text A goes on").clickContinue().verifyClosed();
        assertEquals(window.evaluate("window.clicked"), "dialog Continue");
    }

    @Test
    public void cancelsInTheDialogNotOnThePageBehindIt() {
        dialog.clickCancel().verifyClosed();
        assertEquals(window.evaluate("window.clicked"), "dialog Cancel");
    }

    @Test
    public void findsTheButtonsByTheirTestIdWhateverTheirText() {
        window.setContent(WITH_TEST_IDS);
        dialog.verifyTitle("Title B").verifyText("Text B").clickContinue();
        assertEquals(window.evaluate("window.clicked"), "Yes, send");
        dialog.clickCancel();
        assertEquals(window.evaluate("window.clicked"), "No, go back");
    }

    @Test
    public void waitsForADialogThatAppearsLater() {
        window.evaluate("""
                () => { const dialog = document.querySelector('[role=dialog]'); dialog.remove();
                        setTimeout(() => document.body.append(dialog), 700); }""");
        assertEquals(dialog.root().count(), 0);
        dialog.waitUntilOpen().verifyTitle("Title A");
    }

    @Test
    public void saysThatNoDialogAppeared() {
        window.setContent("<p>No dialog</p>");
        AssertionError missing = expectThrows(AssertionError.class, () -> dialog.waitUntilOpen(500));
        assertEquals(missing.getMessage(), "Expected the dialog to be shown within 500 ms, on about:blank");
    }

    @Test
    public void failsForAnotherTitleOrText() {
        expectThrows(AssertionError.class, () -> dialog.verifyTitle("Page title"));
        expectThrows(AssertionError.class, () -> dialog.verifyTitle("Title"));
        expectThrows(AssertionError.class, () -> dialog.verifyText("Second text"));
    }

    @Test
    public void failsWhileTheDialogIsOpenOrAButtonIsMissing() {
        expectThrows(AssertionError.class, () -> dialog.verifyClosed());
        expectThrows(RuntimeException.class, () -> dialog.click("Save"));
    }
}
