package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * The app's dropdowns: the window's dropdown menu ({@code shared().dropdowns().select("Item A")}) and the filter
 * dropdowns, by the label above them ({@code dropdowns().openFilter("TEST1")}, {@code filterValue("TEST1")}).
 */
public final class Dropdowns {

    /** The dropdown menu's button, found by its data-testid whatever its text. */
    public final Locator menuButton;

    /** The window; its locators heal. */
    private final Page page;

    /** Binds the dropdowns to a window. */
    public Dropdowns(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.menuButton = this.page.locator("button[data-testid^='dropdown-menu']");
    }

    // The dropdown menu

    /** An option of the open dropdown menu, by its exact text. */
    public Locator option(String text) {
        return page.locator("ul[aria-label='Dropdown Menu'] li:has(span:text-is('" + quoted(text) + "'))");
    }

    /** Opens the dropdown menu and clicks an option (reopening the list once if it closed). */
    public void select(String text) {
        try {
            menuButton.click();
            option(text).click(new Locator.ClickOptions().setTimeout(5000));
        } catch (PlaywrightException listClosedTooSoon) {
            menuButton.click();
            option(text).click();
        }
    }

    /** {@link #select} then waits until the window has finished loading ({@link PageLoad}). */
    public void selectAndWait(String text) {
        select(text);
        new PageLoad(page).waitUntilReady();
    }

    // The filter dropdowns

    /** The input of the filter dropdown with this label above it, for example "TEST1". */
    public Locator filterInput(String label) {
        return page.locator(".main-heading_filter_item .dropdownV2-container:has(p.dropdownV2-label:text-is('"
                + quoted(label) + "')) input[data-testid='dropdown-v2-input']");
    }

    /** Clicks the filter dropdown's input, which opens its options. */
    public void openFilter(String label) {
        filterInput(label).click();
    }

    /** The text the filter dropdown's input shows, for example "chose one or more options". */
    public String filterValue(String label) {
        return filterInput(label).inputValue();
    }
}
