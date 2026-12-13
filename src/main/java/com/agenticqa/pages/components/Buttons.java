package com.agenticqa.pages.components;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.femodule.LoginPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.agenticqa.pages.components.SharedComponents.quoted;

/** The app's text buttons: {@code shared().buttons().logout().verifyDisplayed()}, {@code buttons().text("Save")}. */
public final class Buttons {

    /** Text of the log out button (home page). */
    public static final String LOG_OUT = "Log Out";

    /** The keyboard shortcuts button, on every page. */
    public final Locator keyboardShortcutsButton;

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
        this.keyboardShortcutsButton = this.page.locator("button[aria-label='Keyboard shortcuts']");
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
