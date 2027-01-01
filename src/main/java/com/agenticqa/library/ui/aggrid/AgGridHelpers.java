package com.agenticqa.library.ui.aggrid;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.function.BooleanSupplier;

/** Waits and message helpers that {@link AgGridColumns}, {@link AgGridFilters} and {@link AgGridSorting} share. */
final class AgGridHelpers {

    /** How long to wait for each column, in ms. */
    static final int COLUMN_TIMEOUT = 5_000;

    private AgGridHelpers() {}

    /** A selector of ag-grid.json, or an error saying what the grid cannot do without it. */
    static String part(AgGrid grid, String name, String without) {
        String selector = AgGrid.partSelector(name);
        if (selector == null) {
            throw new AssertionError("locators/ag-grid.json has no '" + name + "' for " + grid.name() + ": " + without);
        }
        return selector;
    }

    /** Waits until the element is in the page, else fails naming it. */
    static void waitAttached(Locator element, String what) {
        try {
            element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(COLUMN_TIMEOUT));
        } catch (TimeoutError missing) {
            throw new AssertionError(what + " is not shown within " + COLUMN_TIMEOUT + " ms");
        }
    }

    /** Whether the element becomes visible within the time; a closed window or browser is an error, not false. */
    static boolean visibleWithin(Locator element, int timeoutMs) {
        try {
            element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(timeoutMs));
            return true;
        } catch (TimeoutError notShown) {
            return false;
        }
    }

    /** Checks a condition every 100 ms until it holds or the time is up. */
    static boolean poll(Page page, BooleanSupplier condition, int timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (condition.getAsBoolean()) return true;
            if (System.currentTimeMillis() >= end) return false;
            page.waitForTimeout(100);
        }
    }

    /** A width for messages: 80, or 80.5. */
    static String px(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format("%.1f", value);
    }

    /** The first line of a failure's message. */
    static String firstLine(Throwable e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        return message.lines().findFirst().orElse("");
    }
}
