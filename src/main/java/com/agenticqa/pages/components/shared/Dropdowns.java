package com.agenticqa.pages.components.shared;

import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;
import com.microsoft.playwright.options.WaitForSelectorState;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.regex.Pattern;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/**
 * The app's dropdowns: the window's dropdown menu ({@code shared().dropdowns().select("Item A")}) and the filter
 * dropdowns, by the label above them ({@code dropdowns().openFilter("TEST1")}, {@code filterValue("TEST1")}). Any
 * dropdown field on a page, a dropdownV2, a button dropdown (menu-container) or a React Aria select:
 * {@code dropdowns().selectByTestId("type-dropdown", "Value A")} or {@code selectByLabel("Header 1", "Value A")}. A
 * unit button's right-click list:
 * {@code dropdowns().selectUnit("Value A", OptionUnit.EDIT)}.
 */
@Slf4j
public final class Dropdowns {

    /** The dropdown menu's button, by its test id "dropdown-menu-button", whatever its text. */
    public final Locator menuButton;

    /** How long the open list is given to show the option before the menu is reopened or the step fails. */
    private static final double OPTION_TIMEOUT_MS = 5000;

    /** The options of a unit button's right-click list: AG Grid's menu, or the app's own list "Unit Menu". */
    private static final String UNIT_OPTIONS =
            ".ag-menu-option, [role='menuitem'], [aria-label='Unit Menu'] [role='option']";

    /** A React Aria select: the element right around its hidden native select. */
    private static final String ARIA_SELECT = ":has(> [data-testid='hidden-select-container'])";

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

    // Any dropdown field (dropdownV2, menu-container or React Aria select)

    /**
     * Selects a value in the dropdown field with this data-testid and checks the field shows it: a
     * dropdownV2, a button dropdown (menu-container) or a React Aria select, with the id on the field, on an element
     * around it or, for the last two, on the button. Nothing is clicked if it shows the value already. For fields that hold one value.
     *
     * <pre>{@code
     * shared().dropdowns().selectByTestId("type-dropdown", "Value A");
     * }</pre>
     */
    public Dropdowns selectByTestId(String testId, String value) {
        String around = "[data-testid='" + escaped(testId) + "']";
        Locator field = plainPage.locator(around + " .dropdownV2-container, " + around + ".dropdownV2-container");
        Locator menu = plainPage.locator(around + " .menu-container, " + around + ".menu-container, "
                + ".menu-container:has(button.menu-trigger" + around + ")");
        Locator select = plainPage.locator(around + " " + ARIA_SELECT + ", " + around + ARIA_SELECT + ", "
                + ARIA_SELECT + ":has(> button" + around + ")");
        return selectInAny(field, menu, select, "the dropdown '" + testId + "'", value);
    }

    /**
     * Like {@link #selectByTestId}, for the dropdown field with this label above it: a dropdownV2, or a button
     * dropdown (menu-container) or React Aria select, by its own label or by the form label right before it.
     */
    public Dropdowns selectByLabel(String label, String value) {
        String text = ":text-is('" + escaped(label) + "')";
        Locator field = plainPage.locator(".dropdownV2-container:has(p.dropdownV2-label" + text + ")");
        Locator menu = plainPage.locator(".menu-container:has(p.label" + text + "), label" + text
                + " + .menu-container");
        Locator select = plainPage.locator(ARIA_SELECT + ":has(> :not(button)" + text + "), label" + text
                + " + " + ARIA_SELECT);
        return selectInAny(field, menu, select, "the dropdown '" + label + "'", value);
    }

    /** Waits until the page has one of the three kinds of dropdown, then selects the value in the one it has. */
    private Dropdowns selectInAny(Locator field, Locator menu, Locator select, String name, String value) {
        field.or(menu).or(select).first()
                .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        if (field.count() > 0) return selectIn(field, name, value);
        return menu.count() > 0 ? selectInMenu(menu, name, value) : selectInAriaSelect(select, name, value);
    }

    /**
     * {@link #selectIn} for a React Aria select: its button shows the value, and its list is drawn elsewhere on the
     * page, only while open. Escape closes the list alone.
     */
    private Dropdowns selectInAriaSelect(Locator select, String name, String value) {
        Locator button = select.locator("button[aria-haspopup='listbox']");
        Locator text = plainPage.getByText(value, new Page.GetByTextOptions().setExact(true));
        Locator shown = button.and(text).or(button.locator("*").and(text)).first();
        button.waitFor();
        if (shown.count() > 0) return this;
        if (!"true".equals(button.getAttribute("aria-expanded"))) button.click();
        Locator options = plainPage.locator("[role='listbox'] [role='option']").locator("visible=true");
        Locator option = options.and(text).or(options.filter(new Locator.FilterOptions().setHas(text))).first();
        try {
            option.waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notShown) {
            List<String> texts = options.allInnerTexts().stream().map(String::strip).toList();
            plainPage.keyboard().press("Escape");
            throw new AssertionError(name + " has no value '" + value + "'. It shows: " + texts, notShown);
        }
        option.click();
        assertThat(shown).isVisible();
        return this;
    }

    /**
     * {@link #selectIn} for a button dropdown: its button shows the value, and its list is always in the page, with
     * the class "inactive" while closed. A missing value closes the list by the button: Escape could close the
     * dialog around it.
     */
    private Dropdowns selectInMenu(Locator menu, String name, String value) {
        Locator button = menu.locator("button.menu-trigger");
        Locator title = button.locator(".menu-trigger_title");
        Locator list = menu.locator("nav.menu");
        Pattern shown = Pattern.compile("^\\s*" + inRegExp(value) + "\\s*$");
        if (shown.matcher(title.textContent()).matches()) return this;
        if (menu.locator("nav.menu.inactive").count() > 0) button.click();
        Locator option = list.getByText(value, new Locator.GetByTextOptions().setExact(true))
                .locator("visible=true").first();
        try {
            option.waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notShown) {
            List<String> texts = list.innerText().lines().map(String::strip).filter(t -> !t.isEmpty()).toList();
            button.click();
            throw new AssertionError(name + " has no value '" + value + "'. It shows: " + texts, notShown);
        }
        option.click();
        assertThat(title).hasText(shown);
        return this;
    }

    /** Opens the field unless it is open, clicks the value and checks the field shows it. */
    private Dropdowns selectIn(Locator field, String name, String value) {
        Locator input = field.getByTestId("dropdown-v2-input");
        Pattern shown = Pattern.compile("^\\s*" + inRegExp(value) + "\\s*$");
        if (shown.matcher(input.inputValue()).matches()) return this;
        if (field.locator(".dropdownV2-input-container-open").count() == 0) input.click();
        Locator option = fieldOption(field, value);
        try {
            option.waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notShown) {
            List<String> texts = field.innerText().lines().map(String::strip).filter(t -> !t.isEmpty()).toList();
            plainPage.keyboard().press("Escape");
            throw new AssertionError(name + " has no value '" + value + "'. It shows: " + texts, notShown);
        }
        option.click();
        assertThat(input).hasValue(shown);
        return this;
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
     * Right-clicks the button whose name or text is exactly {@code buttonText} (anywhere on the page, a grid cell
     * included) and clicks the option of the list it opens: {@code selectUnit("Value A", OptionUnit.EDIT)}. If the list has no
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

    /**
     * The button with exactly this name, or with an element in it showing exactly this text: an icon beside the text
     * adds its title to the button's name ("Status: unknown Value A"). Never healed: another unit must not replace it.
     */
    private Locator unitButton(String buttonText) {
        Locator text = plainPage.getByText(buttonText, new Page.GetByTextOptions().setExact(true));
        return plainPage.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(buttonText).setExact(true))
                .or(plainPage.getByRole(AriaRole.BUTTON).filter(new Locator.FilterOptions().setHas(text)))
                .locator("visible=true").first();
    }

    /** Right-clicks the button and waits for the option in the list it opens (never healed). */
    private Locator unitOption(String buttonText, OptionUnit option) {
        unitButton(buttonText).click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
        Locator options = plainPage.locator(UNIT_OPTIONS).locator("visible=true");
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
