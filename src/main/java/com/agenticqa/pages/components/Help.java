package com.agenticqa.pages.components;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/** The help button, on every page; it opens the help page in a new window: {@code shared().help().verify(header)}. */
public final class Help {

    /** The help button. */
    public final Locator button;

    /** The window; its locators never heal. */
    private final Page plainPage;

    /** Binds the help button to a window. */
    public Help(Page page, Healer healer) {
        Page healing = HealingPage.of(page, healer, this);
        this.plainPage = HealingPage.plain(page);
        this.button = healing.locator("button[aria-label='Help']");
    }

    /** Clicks help, which opens a new page, and returns that page once it has loaded. */
    public Page open() {
        Page help = plainPage.waitForPopup(button::click);
        help.waitForLoadState();
        return help;
    }

    /**
     * Opens help, checks the help page's h1 (waiting up to the assertion timeout until it shows
     * {@code expectedHeader}, for example "Price - Help Guide") and closes the help page, pass or fail. This window
     * is left as it was.
     */
    public void verify(String expectedHeader) {
        Page help = open();
        try {
            assertThat(help.locator("h1").first()).hasText(expectedHeader);
        } finally {
            help.close();
        }
    }
}
