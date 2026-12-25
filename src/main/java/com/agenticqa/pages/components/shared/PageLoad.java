package com.agenticqa.pages.components.shared;

import com.agenticqa.config.Config;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.LoadState;
import org.testng.Assert;

/**
 * Whether a window has finished loading; every verifyDisplayed ends with {@code shared().pageLoad().waitUntilReady()},
 * and a click that loads a page can wait for it: {@code shared().pageLoad().clickAndWait(locator)}. Never healed: a
 * loading indicator may rightly be missing.
 */
public final class PageLoad {

    /** Anything that shows a window is still loading; add the app's own loader here, comma-separated. */
    public static final String INDICATORS = "[aria-busy='true'], mat-spinner, mat-progress-spinner, "
            + "mat-progress-bar, .spinner, .loading, .loader, .k-loading-mask, .ngx-spinner-overlay, .blockUI";

    /** True while an element of the selector list given is visible. */
    private static final String NONE_VISIBLE_JS = """
            selector => ![...document.querySelectorAll(selector)].some(e =>
                e.checkVisibility ? e.checkVisibility() : !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length))""";

    /** The visible elements of the selector list given: each one's own tag, visibility, opacity and size. */
    private static final String VISIBLE_INDICATORS_JS = """
            selector => [...document.querySelectorAll(selector)]
                .filter(e => e.checkVisibility ? e.checkVisibility()
                    : !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length))
                .map(e => {
                  const style = getComputedStyle(e), box = e.getBoundingClientRect();
                  return `${e.cloneNode(false).outerHTML.slice(0, 200)} [visibility=${style.visibility}`
                      + ` opacity=${style.opacity} size=${Math.round(box.width)}x${Math.round(box.height)}]`;
                }).join('\\n')""";

    /** True once the body shows a visible element. */
    private static final String SOMETHING_SHOWN_JS = """
            () => !!document.body && [...document.body.querySelectorAll('*')].some(e =>
                e.checkVisibility ? e.checkVisibility() : !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length))""";

    /** The window; its locators never heal. */
    private final Page plainPage;

    /** The loading indicators of {@link #INDICATORS}, visible or not. */
    public final Locator indicators;

    /** Binds to a window. */
    public PageLoad(Page page) {
        this.plainPage = HealingPage.plain(page);
        this.indicators = plainPage.locator(INDICATORS);
    }

    /**
     * Clicks an element that loads a page (a link, a menu option, a Save that reloads) and waits until the window has
     * finished loading, as {@link #waitUntilReady()}. Not for a click that closes the window: use
     * {@link #clickAndWaitForClose}.
     */
    public void clickAndWait(Locator element) {
        element.click();
        waitUntilReady();
    }

    /** Clicks an element that closes this window (a Send in a popup) and waits until it has closed; fails if it stays open. */
    public void clickAndWaitForClose(Locator element) {
        plainPage.waitForClose(element::click);
    }

    /** Whether the window has finished loading right now: the checks of {@link #waitUntilReady()}, never waits or fails. */
    public boolean isReady() {
        try {
            return Boolean.TRUE.equals(plainPage.evaluate("() => document.readyState === 'complete'"))
                    && Boolean.TRUE.equals(plainPage.evaluate(SOMETHING_SHOWN_JS))
                    && Boolean.TRUE.equals(plainPage.evaluate(NONE_VISIBLE_JS, INDICATORS));
        } catch (PlaywrightException navigatingOrClosed) {
            return false;
        }
    }

    /**
     * Waits until the window has loaded, shows something and no loading indicator is visible (each up to
     * gui.openTimeoutMs). Call it last in verifyDisplayed, after the checks that prove the new page is there.
     */
    public void waitUntilReady() {
        waitUntilReady(Config.getGuiOpenTimeoutMs());
    }

    /** {@link #waitUntilReady()} with another timeout per wait, in ms. */
    public void waitUntilReady(double timeoutMs) {
        try {
            plainPage.waitForLoadState(LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(timeoutMs));
        } catch (PlaywrightException notLoaded) {
            failIfClosed(notLoaded);
            Assert.fail("The window '" + plainPage.url() + "' did not finish loading within " + timeoutMs + " ms");
        }
        try {
            plainPage.waitForFunction(SOMETHING_SHOWN_JS, null,
                    new Page.WaitForFunctionOptions().setTimeout(timeoutMs));
        } catch (PlaywrightException blank) {
            failIfClosed(blank);
            Assert.fail("The window '" + plainPage.url() + "' shows nothing after " + timeoutMs + " ms");
        }
        try {
            plainPage.waitForFunction(NONE_VISIBLE_JS, INDICATORS,
                    new Page.WaitForFunctionOptions().setTimeout(timeoutMs));
        } catch (PlaywrightException stillLoading) {
            failIfClosed(stillLoading);
            Assert.fail("The window '" + plainPage.url() + "' has not finished loading after " + timeoutMs
                    + " ms: a loading indicator is still visible (PageLoad.INDICATORS):\n" + visibleIndicators());
        }
    }

    /** Fails saying the window was closed, when that is what ended a wait: it was not slow, it is gone. */
    private void failIfClosed(PlaywrightException ended) {
        if (!plainPage.isClosed() && !String.valueOf(ended.getMessage()).contains("has been closed")) return;
        Assert.fail("The window '" + plainPage.url() + "' was closed while waiting for it to finish loading. If the"
                + " click before it closes the window, use clickAndWaitForClose instead of clickAndWait", ended);
    }

    /** The loading indicators visible now, one per line, for the failure message; never fails itself. */
    private String visibleIndicators() {
        try {
            String found = (String) plainPage.evaluate(VISIBLE_INDICATORS_JS, INDICATORS);
            return found.isEmpty() ? "none any more: it went away just after the wait ended" : found;
        } catch (PlaywrightException navigatingOrClosed) {
            return "not known: the window is loading another page";
        }
    }
}
