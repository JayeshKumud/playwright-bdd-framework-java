package com.agenticqa.pages.components;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.agenticqa.pages.components.SharedComponents.quoted;

/** A filter dropdown, by the label above it: {@code shared().filterDropdown("TEST1").open()}. */
public final class FilterDropdown {

    /** The filter dropdown's input. */
    public final Locator input;

    /** Binds the filter dropdown with this label to a window. */
    public FilterDropdown(Page page, Healer healer, String label) {
        Page healing = HealingPage.of(page, healer, this);
        this.input = healing.locator(".main-heading_filter_item .dropdownV2-container:has(p.dropdownV2-label:text-is('"
                + quoted(label) + "')) input[data-testid='dropdown-v2-input']");
    }

    /** Clicks the input, which opens the options. */
    public void open() {
        input.click();
    }

    /** The text the input shows, for example "chose one or more options". */
    public String value() {
        return input.inputValue();
    }
}
