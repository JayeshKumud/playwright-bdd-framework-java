package com.agenticqa.pages.components;

import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Page;

/**
 * The pieces every page has, one class each, bound to the window of the page object that asked:
 * {@code pricePage.shared().help().verify("Price - Help Guide")}, {@code shared().dropdown().select("Item A")}.
 * A new shared piece is a new class in this package plus one method below.
 */
public final class SharedComponents {

    private final Page page;
    private final Healer healer;

    /** Binds the shared components to a window. */
    public SharedComponents(Page page, Healer healer) {
        this.page = page;
        this.healer = healer;
    }

    /** The help button and the help page it opens. */
    public Help help() {
        return new Help(page, healer);
    }

    /** The window's dropdown menu and its options. */
    public Dropdown dropdown() {
        return new Dropdown(page, healer);
    }

    /** The filter dropdown with this label above it, for example "TEST1". */
    public FilterDropdown filterDropdown(String label) {
        return new FilterDropdown(page, healer, label);
    }

    /** The text buttons: log out, keyboard shortcuts, role buttons, any button by its text. */
    public Buttons buttons() {
        return new Buttons(page, healer);
    }

    /** The window's load state and loading indicators: {@code shared().loading().waitUntilReady()}. */
    public Loading loading() {
        return new Loading(page);
    }

    /** A text for a selector between single quotes. */
    static String quoted(String text) {
        return text.replace("\\", "\\\\").replace("'", "\\'");
    }
}
