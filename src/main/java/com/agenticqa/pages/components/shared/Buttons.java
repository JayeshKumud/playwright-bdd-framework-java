package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.femodule.LoginPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.MouseButton;

import java.util.List;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;
import static org.testng.Assert.fail;
import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * The app's buttons: {@code shared().buttons().verifyHelp("Price - Help Guide")},
 * {@code buttons().logout().verifyDisplayed()}, {@code buttons().text("Save")}, {@code buttons().clickAndWait("Save")}.
 */
public final class Buttons {

    private static final double OPTION_TIMEOUT_MS = 5000;

    /** Text of the log out button (home page). */
    public static final String LOG_OUT = "Log Out";

    /** The help button, on every page; it opens the help page in a new window. */
    public final Locator help;

    /** The keyboard shortcuts button, on every page. */
    public final Locator keyboardShortcutsButton;

    /** The app's Back button, by its name: its text, or the aria-label of an icon. Not the browser's back button. */
    public final Locator back;

    /** The log out button of the home page: {@code text(LOG_OUT)}. */
    public final Locator logoutButton;

    /** The window; its locators heal. */
    private final Page page;

    /** The same window; its locators never heal. */
    private final Page plainPage;

    /** The scenario's healer, for the page objects the actions return. */
    private final Healer healer;

    /** Binds the buttons to a window. */
    public Buttons(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.plainPage = HealingPage.plain(page);
        this.healer = healer;
        this.help = this.page.locator("button[aria-label='Help']");
        this.keyboardShortcutsButton = this.page.locator("button[aria-label='Keyboard shortcuts']");
        this.back = this.page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Back").setExact(true));
        this.logoutButton = text(LOG_OUT);
    }

    /** The {@code data-testid="button"} button whose div shows this text, for example "Log Out". */
    public Locator text(String text) {
        return page.locator("button[type='button'][data-testid='button']:has(div:text-is('" + quoted(text) + "'))");
    }

    /** The home page's role button, shown after a role is selected. */
    public Locator role(String role) {
        return text(role);
    }

    /** {@link #rightClickAndSelect(String, String)} with a standard option: {@code rightClickAndSelect("Value A", EDIT)}. */
    public void rightClickAndSelect(String buttonText, ContextMenuOption option) {
        rightClickAndSelect(buttonText, option.text());
    }

    /**
     * Right-clicks the button whose name is exactly {@code buttonText} (anywhere on the page, a grid cell included),
     * then clicks the option of the list that opens whose text is exactly {@code option}:
     * {@code shared().buttons().rightClickAndSelect("Value A", "Option 1")}. If the list has no such option it is
     * closed and the step fails, naming the options it shows.
     */
    public void rightClickAndSelect(String buttonText, String option) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(buttonText).setExact(true))
                .locator("visible=true").first()
                .click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
        Locator options = page.locator(".ag-menu-option, [role='menuitem']").locator("visible=true");
        Locator item = options.filter(new Locator.FilterOptions()
                .setHas(page.getByText(option, new Page.GetByTextOptions().setExact(true)))).first();
        try {
            item.waitFor(new Locator.WaitForOptions().setTimeout(OPTION_TIMEOUT_MS));
        } catch (PlaywrightException notShown) {
            List<String> shown = options.allInnerTexts().stream().map(String::strip).filter(t -> !t.isEmpty()).toList();
            page.keyboard().press("Escape");
            fail("After a right click on the button '" + buttonText + "' the list has no option '" + option
                    + "'. It shows: " + shown);
        }
        item.click();
    }

    /** Clicks the button with this text, then waits until the window has finished loading ({@link PageLoad}). */
    public void clickAndWait(String text) {
        new PageLoad(plainPage).clickAndWait(text(text));
    }

    /** Clicks help, which opens a new page, and returns that page once it has loaded. This window stays current. */
    public Page openHelp() {
        Page helpPage = plainPage.waitForPopup(help::click);
        helpPage.waitForLoadState();
        return helpPage;
    }

    /**
     * Opens help, checks the help page's h1 (waiting up to the assertion timeout until it shows
     * {@code expectedHeader}, for example "Price - Help Guide") and closes the help page, pass or fail. This window
     * is left as it was.
     */
    public void verifyHelp(String expectedHeader) {
        Page helpPage = openHelp();
        try {
            assertThat(helpPage.locator("h1").first()).hasText(expectedHeader);
        } finally {
            helpPage.close();
        }
    }

    /** Clicks the app's Back button, then waits until the window has finished loading ({@link PageLoad}). */
    public void goBack() {
        new PageLoad(plainPage).clickAndWait(back);
    }

    /** Clicks the keyboard shortcuts button. */
    public void openKeyboardShortcuts() {
        keyboardShortcutsButton.click();
    }

    /**
     * Clicks log out (on the home page) and returns the login page of this window, unchecked, for the caller to
     * chain: {@code pages.home().shared().buttons().logout().verifyDisplayed()}.
     */
    public LoginPage logout() {
        logoutButton.click();
        return new LoginPage(plainPage, healer);
    }
}
