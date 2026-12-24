package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Page;

/**
 * The pieces every page has, bound to the window of the page object that asked:
 * {@code pricePage.shared().buttons().verifyHelp("Price - Help Guide")}, {@code shared().dropdowns().select("Item A")},
 * {@code shared().pageLoad().waitUntilReady()}. A new shared piece is a new class in this package plus one method
 * below; the application's own components (one module's, like a zone picker) go in {@code pages.components}.
 */
public final class SharedComponents {

    private final Page page;
    private final Healer healer;

    /** Binds the shared components to a window. */
    public SharedComponents(Page page, Healer healer) {
        this.page = page;
        this.healer = healer;
    }

    /** The buttons: help, keyboard shortcuts, log out, role buttons, any button by its text. */
    public Buttons buttons() {
        return new Buttons(page, healer);
    }

    /** The dropdowns: the window's dropdown menu, and the filter dropdowns by their label. */
    public Dropdowns dropdowns() {
        return new Dropdowns(page, healer);
    }

    /** The date and time fields, by their group's id: {@code dateTimeFields().enterTime("start_time", "17:02")}. */
    public DateTimeFields dateTimeFields() {
        return new DateTimeFields(page);
    }

    /** The on/off switches, by their data-testid: {@code switches().turnOff("start-time-toggle-btn")}. */
    public Switches switches() {
        return new Switches(page);
    }

    /** The checkboxes, by their label: {@code checkbox().check("Item A")}. */
    public Checkbox checkbox() {
        return new Checkbox(page);
    }

    /** The open dialog: {@code dialog().verifyTitle("Title A").clickContinue()}. */
    public Dialog dialog() {
        return new Dialog(page);
    }

    /** Whether the window has finished loading, and clicks that wait for it: {@code pageLoad().waitUntilReady()}. */
    public PageLoad pageLoad() {
        return new PageLoad(page);
    }

    /** A text for a selector between single quotes. */
    static String quoted(String text) {
        return text.replace("\\", "\\\\").replace("'", "\\'");
    }
}
