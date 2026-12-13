package com.agenticqa.pages.components;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import static com.agenticqa.pages.components.SharedComponents.quoted;

/** The window's dropdown menu: {@code shared().dropdown().select("Item A")}. */
public final class Dropdown {

    /** The dropdown button, found by its data-testid whatever its text. */
    public final Locator button;

    /** The window; its locators heal. */
    private final Page page;

    /** Binds the dropdown to a window. */
    public Dropdown(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.button = this.page.locator("button[data-testid^='dropdown-menu']");
    }

    /** An option of the open dropdown, by its exact text. */
    public Locator option(String text) {
        return page.locator("ul[aria-label='Dropdown Menu'] li:has(span:text-is('" + quoted(text) + "'))");
    }

    /** Opens the dropdown and clicks an option (reopening the list once if it closed). */
    public void select(String text) {
        try {
            button.click();
            option(text).click(new Locator.ClickOptions().setTimeout(5000));
        } catch (PlaywrightException listClosedTooSoon) {
            button.click();
            option(text).click();
        }
    }
}
