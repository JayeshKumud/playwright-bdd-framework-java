package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * The app's dropdowns: the window's dropdown menu ({@code shared().dropdowns().select("Item A")}) and the filter
 * dropdowns, by the label above them ({@code dropdowns().openFilter("TEST1")}, {@code filterValue("TEST1")}).
 */
@Slf4j
public final class Dropdowns {

    /** The dropdown menu's button, by its test id "dropdown-menu-button", whatever its text. */
    public final Locator menuButton;

    /** How long the open list is given to show the option before the menu is reopened or the step fails. */
    private static final double OPTION_TIMEOUT_MS = 5000;

    /** The window; its locators heal. */
    private final Page page;
    /** The same window, never healing: the menu's list and options are there or not, healing would pick another. */
    private final Page plainPage;

    /** Binds the dropdowns to a window. */
    public Dropdowns(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.plainPage = HealingPage.plain(page);
        this.menuButton = this.page.getByTestId("dropdown-menu-button");
    }

    // The dropdown menu

    /** The open dropdown menu's list (never healed). */
    public Locator menuList() {
        return plainPage.locator("ul[aria-label='Dropdown Menu']");
    }

    /** An option of the open dropdown menu, by its role and exact name (never healed). */
    public Locator option(String text) {
        return menuList().getByRole(AriaRole.OPTION, new Locator.GetByRoleOptions().setName(text).setExact(true));
    }

    /**
     * Opens the dropdown menu and clicks an option. The menu is reopened once only when its list closed by itself
     * (it sometimes does right after opening). When the list is open but has no such option, the menu is closed
     * and the step fails at once, listing the options it shows.
     */
    public void select(String text) {
        boolean reopened = false;
        menuButton.click();
        if (!showsOption(text)) {
            failIfListOpenWithout(text);
            reopen(text);
            reopened = true;
        }
        try {
            option(text).click(new Locator.ClickOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notClicked) {
            if (reopened || menuList().isVisible()) throw notClicked;   // the list is open: reopening would not help
            reopen(text);
            option(text).click();
        }
    }

    /** Opens the menu again after its list closed by itself. */
    private void reopen(String text) {
        log.info("The dropdown menu closed before '{}' was clicked: opening it again", text);
        menuButton.click();
    }

    /** When the list is open without the option: closes the menu, else its wrapper blocks every later click, and fails. */
    private void failIfListOpenWithout(String text) {
        if (!menuList().isVisible()) return;
        List<String> shown = menuList().locator("li").allInnerTexts().stream().map(String::strip).toList();
        plainPage.keyboard().press("Escape");
        throw new AssertionError("The dropdown menu has no option '" + text + "'. Options: " + shown);
    }

    /** Whether the option shows within {@link #OPTION_TIMEOUT_MS}. */
    private boolean showsOption(String text) {
        try {
            option(text).waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
            return true;
        } catch (PlaywrightException notShown) {
            return false;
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
