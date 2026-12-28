package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/**
 * The app's checkboxes, of both kinds (React Aria's {@code data-v2="checkbox"} and {@code .checkbox-container}), found
 * by the whole text of their label: {@code shared().checkbox().check("Item A")}, {@code uncheck(label)},
 * {@code verifyChecked(label)}, {@code verifyUnchecked(label)}, {@code isChecked(label)}. The real input may be
 * hidden, so its state is read from it but the visible label is clicked. Checkboxes in a grid's rows are
 * found with {@code agGrid().elements(match, "checkbox")} instead.
 */
public final class Checkbox {

    /** The window; its locators never heal (a similar checkbox must not replace another). */
    private final Page plainPage;

    /** Binds the checkboxes to a window. */
    public Checkbox(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /**
     * The checkbox with this label (its whole text, capitals included): the input itself, so Playwright's
     * {@code isChecked()} and {@code assertThat(...).isChecked()} work on it. To tick it use {@link #check}, which also
     * works when the input is hidden.
     */
    public Locator byLabel(String label) {
        return plainPage.getByLabel(label, new Page.GetByLabelOptions().setExact(true))
                .and(plainPage.locator("input[type='checkbox']"));
    }

    /** Waits until the checkbox is ticked, else fails; never clicks. */
    public Checkbox verifyChecked(String label) {
        assertThat(byLabel(label)).isChecked();
        return this;
    }

    /** Waits until the checkbox is there and not ticked, else fails; never clicks. */
    public Checkbox verifyUnchecked(String label) {
        assertThat(byLabel(label)).not().isChecked();
        return this;
    }

    /** Whether the checkbox is ticked now (it waits for the checkbox to be there). */
    public boolean isChecked(String label) {
        return byLabel(label).isChecked();
    }

    /** Ticks the checkbox, and checks it is; nothing is clicked if it is ticked already. */
    public Checkbox check(String label) {
        return set(label, true);
    }

    /** Unticks the checkbox, and checks it is; nothing is clicked if it is not ticked. */
    public Checkbox uncheck(String label) {
        return set(label, false);
    }

    /**
     * Clicks the label around the checkbox if it is not in the wanted state, then waits until it is. The label takes the
     * click whether the input is hidden or lies, invisible, over the text.
     */
    private Checkbox set(String label, boolean checked) {
        if (isChecked(label) != checked) {
            byLabel(label).locator("xpath=ancestor::label[1]").click();
        }
        return checked ? verifyChecked(label) : verifyUnchecked(label);
    }
}
