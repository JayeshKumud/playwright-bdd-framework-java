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

    /** The other kind, a modal box: no dialog role, and an icon button to close it. CLOSE is what its buttons do. */
    private static final String MODAL_BOX = """
            <h1>Page title</h1><button>Confirm</button>
            <div tabindex="-1" data-testid="modal-box" class="modal-container show modal-container-Transactional">
              <div class="modal-component">
                <div class="modal-component__header"><h6 class="label"></h6><h1>Title C</h1></div>
                <button type="button" class="modal-component__close" data-testid="primary-action-btn">x</button>
              </div>
              <div class="modal-body false"><p>Text C</p></div>
              <div class="modal-footer"><button type="button">Cancel</button><button type="button">Confirm</button></div>
            </div>
            <script>
              const box = document.querySelector('.modal-container');
              document.querySelector('.modal-footer').addEventListener('click', e => {
                window.clicked = 'modal ' + e.target.textContent;
                setTimeout(() => { CLOSE; }, 300);
              });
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

    @DataProvider
    public Object[][] waysToClose() {
        return new Object[][] {{"box.remove()"}, {"box.classList.remove('show')"}};
    }

    @Test(dataProvider = "waysToClose")
    public void worksOnAModalBoxToo(String close) {
        window.setContent(MODAL_BOX.replace("CLOSE", close));
        dialog.waitUntilOpen().verifyTitle("Title C").verifyText("Text C").click("Confirm").verifyClosed();
        assertEquals(window.evaluate("window.clicked"), "modal Confirm");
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
