package com.agenticqa.pages.components.shared;

import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.regex.Pattern;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/**
 * The app's dropdowns: the window's dropdown menu ({@code shared().dropdowns().select("Item A")}) and the filter
 * dropdowns, by the label above them ({@code dropdowns().openFilter("TEST1")}, {@code filterValue("TEST1")}). Any
 * dropdown field (dropdownV2) on a page: {@code dropdowns().selectByTestId("type-dropdown", "Value A")} or
 * {@code selectByLabel("Header 1", "Value A")}. A unit button's right-click list:
 * {@code dropdowns().selectUnit("Value A", OptionUnit.EDIT)}.
 */
@Slf4j
public final class Dropdowns {

    /** The dropdown menu's button, by its test id "dropdown-menu-button", whatever its text. */
    public final Locator menuButton;

    /** How long the open list is given to show the option before the menu is reopened or the step fails. */
    private static final double OPTION_TIMEOUT_MS = 5000;

    /** How long the options are given to show after each scroll of an open field's list. */
    private static final double SCROLL_PAUSE_MS = 500;

    /**
     * Scrolls the open list, inside the field or around the options elsewhere on the page: to its top the first
     * time, then down by most of its height. Returns whether there was a list to scroll and it was not at its end.
     */
    private static final String SCROLL_LIST = """
            (field, fromTop) => {
              const scrolls = e => e.clientHeight > 0 && e.scrollHeight > e.clientHeight + 1
                  && /auto|scroll|overlay/.test(getComputedStyle(e).overflowY);
              let list = [...field.querySelectorAll('*')].find(scrolls);
              for (const option of list ? [] : document.querySelectorAll('[role="option"]')) {
                if (!option.getClientRects().length) continue;
                let e = option.parentElement;
                while (e && e !== document.body && !scrolls(e)) e = e.parentElement;
                if (e && e !== document.body) { list = e; break; }
              }
              if (!list) return false;
              const before = list.scrollTop;
              const top = fromTop ? 0 : before + list.clientHeight * 0.8;
              list.scrollTo({ top, behavior: 'instant' });
              return fromTop || list.scrollTop > before;
            }""";

    /** Sends a mouse click to the innermost element of an option, so whichever element around it listens gets it. */
    private static final String CLICK_INSIDE = """
            option => {
              let e = option;
              while (e.children.length === 1) e = e.children[0];
              for (const type of ['mousedown', 'mouseup', 'click'])
                e.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, view: window }));
            }""";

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
                + escaped(label) + "')) input[data-testid='dropdown-v2-input']");
    }

    /** Clicks the filter dropdown's input, which opens its options. */
    public void openFilter(String label) {
        filterInput(label).click();
    }

    /** The text the filter dropdown's input shows, for example "chose one or more options". */
    public String filterValue(String label) {
        return filterInput(label).inputValue();
    }

    // Any dropdown field (dropdownV2)

    /**
     * Selects a value in the dropdown field with this data-testid (on the field or an element around it) and checks
     * the field shows it. Nothing is clicked if it shows the value already. A long list is
     * scrolled until it shows the value. For fields that hold one value.
     *
     * <pre>{@code
     * shared().dropdowns().selectByTestId("type-dropdown", "Value A");
     * }</pre>
     */
    public Dropdowns selectByTestId(String testId, String value) {
        String around = "[data-testid='" + escaped(testId) + "']";
        return selectIn(plainPage.locator(around + " .dropdownV2-container, " + around + ".dropdownV2-container"),
                "the dropdown '" + testId + "'", value);
    }

    /** Like {@link #selectByTestId}, for the dropdown field with this label above it. */
    public Dropdowns selectByLabel(String label, String value) {
        return selectIn(plainPage.locator(".dropdownV2-container:has(p.dropdownV2-label:text-is('" + escaped(label)
                + "'))"), "the dropdown '" + label + "'", value);
    }

    /** Opens the field unless it is open, clicks the value and checks the field shows it. */
    private Dropdowns selectIn(Locator field, String name, String value) {
        Locator input = field.getByTestId("dropdown-v2-input");
        Pattern shown = Pattern.compile("^\\s*" + inRegExp(value) + "\\s*$");
        if (shown.matcher(input.inputValue()).matches()) return this;
        if (field.locator(".dropdownV2-input-container-open").count() == 0) input.click();
        Locator option = fieldOption(field, value);
        if (!scrollsTo(option, field)) {
            List<String> texts = field.innerText().lines().map(String::strip).filter(t -> !t.isEmpty()).toList();
            plainPage.keyboard().press("Escape");
            throw new AssertionError(name + " has no value '" + value + "'. It shows: " + texts);
        }
        clickOption(option, value);
        assertThat(input).hasValue(shown);
        return this;
    }

    /**
     * Clicks an option of an open field. When the mouse cannot reach it, as with the last option of a list that runs
     * under the page's footer or below the window, the click is sent to the option itself and a warning is logged.
     */
    private void clickOption(Locator option, String value) {
        try {
            option.click(new Locator.ClickOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (TimeoutError notReached) {
            if (!option.isVisible()) throw notReached;
            log.warn("The mouse cannot reach the option '{}' (covered or outside the window): sending it the click. {}",
                    value, notReached.getMessage());
            option.evaluate(CLICK_INSIDE);
        }
    }

    /**
     * Waits for the option of an open field, scrolling the list from its top to its end: a long list may put its
     * lower options on the page only when it is scrolled to them. False when the list stands still for
     * {@link #OPTION_TIMEOUT_MS} without the option.
     */
    private boolean scrollsTo(Locator option, Locator field) {
        boolean fromTop = true;
        long deadline = System.nanoTime() + (long) (OPTION_TIMEOUT_MS * 1_000_000);
        while (System.nanoTime() < deadline) {
            try {
                option.waitFor(new Locator.WaitForOptions().setTimeout(SCROLL_PAUSE_MS));
                return true;
            } catch (TimeoutError notShownYet) {
                if ((Boolean) field.evaluate(SCROLL_LIST, fromTop)) {
                    fromTop = false;
                    deadline = System.nanoTime() + (long) (OPTION_TIMEOUT_MS * 1_000_000);
                }
            }
        }
        return false;
    }

    /**
     * A value of an open field, by its exact text: the list item (li) holding it, as the item takes the clicks and
     * not the text inside it; else the element with the text inside the field, or an option of a list the app draws
     * elsewhere on the page. Never the field's own label.
     */
    private Locator fieldOption(Locator field, String value) {
        Locator text = plainPage.getByText(value, new Page.GetByTextOptions().setExact(true));
        return field.locator("li").filter(new Locator.FilterOptions().setHas(text))
                .or(field.locator(":not(.dropdownV2-label)")
                        .and(field.getByText(value, new Locator.GetByTextOptions().setExact(true))))
                .or(plainPage.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(value).setExact(true)))
                .locator("visible=true").first();
    }

    /**
     * The text for a selector between single quotes: only \\ and ' are escaped, no quotes added. Kept in this class
     * so a copy of it does not depend on another project's helper.
     */
    private static String escaped(String text) {
        return text.replace("\\", "\\\\").replace("'", "\\'");
    }

    /** The text for a regular expression run in the browser (no \\Q...\\E there), any spaces matching any spaces. */
    private static String inRegExp(String text) {
        return text.strip().replaceAll("[.*+?^${}()|\\[\\]\\\\]", "\\\\$0").replaceAll("\\s+", "\\\\s+");
    }

    // A unit button's right-click list

    /**
     * Right-clicks the button whose name is exactly {@code buttonText} (anywhere on the page, a grid cell included)
     * and clicks the option of the list it opens: {@code selectUnit("Value A", OptionUnit.EDIT)}. If the list has no
     * such option it is closed and the step fails at once, naming the options it shows.
     */
    public void selectUnit(String buttonText, OptionUnit option) {
        unitOption(buttonText, option).click();
    }

    /**
     * {@link #selectUnit} for an option that opens a window: the right click opens only the list, and the click on
     * the option is the one waited on for the new window. That window's title is checked ({@code title} null
     * accepts any new window) and it becomes current, so the steps after it work on it:
     * {@code selectUnitAndOpen("Value A", OptionUnit.VIEW, "Window Title")}. Works inside a scenario only.
     */
    public Page selectUnitAndOpen(String buttonText, OptionUnit option, String title) {
        WindowNavigator windows = TestSession.current().kept(WindowNavigator.class);
        if (windows == null) {
            throw new IllegalStateException("No WindowNavigator in this scenario: a step class that has one injected"
                    + " creates it, so selectUnitAndOpen works only in a scenario with window steps");
        }
        Locator item = unitOption(buttonText, option);
        return windows.open(item::click, title);
    }

    /** Right-clicks the button and waits for the option in the list it opens (never healed). */
    private Locator unitOption(String buttonText, OptionUnit option) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(buttonText).setExact(true))
                .locator("visible=true").first()
                .click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
        Locator options = plainPage.locator(".ag-menu-option, [role='menuitem']").locator("visible=true");
        Locator item = options.filter(new Locator.FilterOptions()
                .setHas(plainPage.getByText(option.text(), new Page.GetByTextOptions().setExact(true)))).first();
        try {
            item.waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notShown) {
            List<String> shown = options.allInnerTexts().stream().map(String::strip).filter(t -> !t.isEmpty()).toList();
            plainPage.keyboard().press("Escape");
            throw new AssertionError("After a right click on the button '" + buttonText + "' the list has no option '"
                    + option.text() + "'. It shows: " + shown);
        }
        return item;
    }
}
