package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;
import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * The app's checkboxes, of both kinds (React Aria's {@code data-v2="checkbox"} and {@code .checkbox-container}), found
 * by the whole text of their label: {@code shared().checkbox().check("Item A")}, {@code uncheck(label)},
 * {@code verifyChecked(label)}, {@code verifyUnchecked(label)}, {@code isChecked(label)}. The real input may be
 * hidden, so its state is read from it but the visible label is clicked. Checkboxes in a grid's rows are
 * found with {@code agGrid().elements(match, "checkbox")} instead.
 */
public final class Checkbox {

    /** The visible text of a checkbox, in either kind. */
    private static final String LABEL = "[data-slot='label'], .checkbox_text";

    /** The window; its locators never heal (a similar checkbox must not replace another). */
    private final Page plainPage;

    /** Binds the checkboxes to a window. */
    public Checkbox(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /** The checkbox with this label (its whole text, capitals included): the element around the input and label. */
    public Locator byLabel(String label) {
        String text = ":text-is('" + quoted(label) + "')";
        return plainPage.locator("[data-v2='checkbox']:has([data-slot='label']" + text + "), "
                + ".checkbox-container:has(.checkbox_text" + text + ")");
    }

    /** Waits until the checkbox is ticked, else fails; never clicks. */
    public Checkbox verifyChecked(String label) {
        assertThat(input(label)).isChecked();
        return this;
    }

    /** Waits until the checkbox is there and not ticked, else fails; never clicks. */
    public Checkbox verifyUnchecked(String label) {
        assertThat(input(label)).not().isChecked();
        return this;
    }

    /** Whether the checkbox is ticked now (it waits for the checkbox to be there). */
    public boolean isChecked(String label) {
        return input(label).isChecked();
    }

    /** Ticks the checkbox, and checks it is; nothing is clicked if it is ticked already. */
    public Checkbox check(String label) {
        return set(label, true);
    }

    /** Unticks the checkbox, and checks it is; nothing is clicked if it is not ticked. */
    public Checkbox uncheck(String label) {
        return set(label, false);
    }

    /** Clicks the label if the checkbox is not in the wanted state, then waits until it is. */
    private Checkbox set(String label, boolean checked) {
        if (isChecked(label) != checked) {
            byLabel(label).locator(LABEL).click();
        }
        return checked ? verifyChecked(label) : verifyUnchecked(label);
    }

    /** The input that holds the state. */
    private Locator input(String label) {
        return byLabel(label).locator("input[type='checkbox']");
    }
}
