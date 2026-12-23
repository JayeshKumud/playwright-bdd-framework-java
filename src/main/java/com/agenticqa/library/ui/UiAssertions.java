package com.agenticqa.library.ui;

import com.agenticqa.config.Config;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.WaitForSelectorState;
import org.testng.Assert;

/**
 * Clear TestNG checks for any window or element, with messages that name what was missing: assertVisible, assertTitle.
 * The actions on the pieces every page has are in {@code pages.components} ({@code page.shared()...}).
 */
public final class UiAssertions {

    private UiAssertions() {}

    /** Waits up to ui.waits.assertionMs for an element to be visible, else fails with a TestNG message naming it. */
    public static void assertVisible(Locator element, String what) {
        assertVisible(element, what, Config.getAssertionMs());
    }

    /**
     * {@link #assertVisible(Locator, String)} with its own wait, for an element that takes longer than
     * ui.waits.assertionMs to show: {@code assertVisible(page.saveButton, "the Save button", 30_000)}.
     */
    public static void assertVisible(Locator element, String what, double timeoutMs) {
        try {
            element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(timeoutMs));
        } catch (PlaywrightException notShown) {
            Assert.fail("Expected " + what + " to be shown within " + (long) timeoutMs + " ms, on "
                    + element.page().url());
        }
    }

    /** Waits up to ui.waits.assertionMs for the window title (often set by script), then asserts it. */
    public static void assertTitle(Page page, String expected) {
        try {
            page.waitForFunction("t => document.title === t", expected,
                    new Page.WaitForFunctionOptions().setTimeout(Config.getAssertionMs()));
        } catch (PlaywrightException otherTitle) {
            // the assert below reports the title found
        }
        Assert.assertEquals(page.title(), expected, "browser page title on " + page.url());
    }
}
