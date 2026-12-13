package com.agenticqa.library.ui.aggrid;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.ViewportSize;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static com.agenticqa.library.ui.aggrid.AgGridHelpers.COLUMN_TIMEOUT;
import static com.agenticqa.library.ui.aggrid.AgGridHelpers.px;
import static com.agenticqa.library.ui.aggrid.AgGridHelpers.waitAttached;

/**
 * A grid's columns: shown, width, resize and min/max width; each failure names the column.
 * {@code pages.price().agGrid().waitUntilLoaded().columns().resize("Header 1", 40, null, null)}
 */
public final class AgGridColumns {

    /** Allowed width difference after a resize, in px. */
    public static final double WIDTH_TOLERANCE = 1;

    /** How far past a limit {@link #verifyMaxWidth} and {@link #verifyMinWidth} drag, in px. */
    private static final int PAST_LIMIT = 50;

    private final AgGrid grid;

    /** @param grid the grid whose columns these are */
    AgGridColumns(AgGrid grid) {
        this.grid = grid;
    }

    /** Checks every column is shown (scrolled into view); fails once, naming all missing ones. */
    public AgGridColumns verifyVisible(List<String> headers) {
        List<String> missing = new ArrayList<>();
        for (String header : headers) {
            Locator cell = grid.headerCell(header);
            try {
                cell.scrollIntoViewIfNeeded(new Locator.ScrollIntoViewIfNeededOptions().setTimeout(COLUMN_TIMEOUT));
                cell.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(COLUMN_TIMEOUT));
            } catch (PlaywrightException notShown) {
                missing.add(header);
            }
        }
        if (!missing.isEmpty()) {
            throw new AssertionError(missing.size() + " of the " + headers.size() + " columns are not shown in "
                    + grid.name() + ": " + missing + " (expected " + headers + ")");
        }
        return this;
    }

    /** A column's width in px, from its header; fails if the column is not shown. */
    public double width(String header) {
        Locator cell = grid.headerCell(header);
        waitAttached(cell, "the column '" + header + "' of " + grid.name());
        cell.scrollIntoViewIfNeeded();
        BoundingBox box = cell.boundingBox();
        if (box == null) throw new AssertionError("The column '" + header + "' of " + grid.name() + " is not shown");
        return box.width;
    }

    /**
     * Drags a column's resize handle by {@code by} px (negative narrows) and checks the new width. Returns
     * [before, after].
     *
     * Without limits (both null), only the direction is checked: a positive {@code by} must leave the column wider
     * than it was, a negative one narrower, by any amount, as a maxWidth, a minWidth or flex may stop it short. With a
     * limit, the width must be exactly before + by, kept within it (200 px past maxWidth 250 stops at 250).
     *
     * @example
     * For Header1 90 px wide with a maxWidth of 150,
     * resize("Header1", 100, null, null) returns [90, 150], as 150 is wider than 90;
     * resize("Header1", 100, null, 150.0) returns the same, as 90 + 100 kept within 150 is 150.
     * For Header1 already 150 px wide, resize("Header1", 100, null, null) fails: it cannot get any wider.
     */
    public double[] resize(String header, double by, Double minWidth, Double maxWidth) {
        boolean exact = minWidth != null || maxWidth != null;
        if (!exact && by == 0) {
            throw new IllegalArgumentException("Resize the column '" + header
                    + "' by more or less than 0 px: 0 leaves it as it is");
        }
        String resize = part("headerResize", "its columns cannot be resized");
        double before = width(header);
        double min = minWidth == null ? 0 : minWidth;
        double max = maxWidth == null ? Double.POSITIVE_INFINITY : maxWidth;
        if (min > max) throw new IllegalArgumentException("minWidth " + min + " is more than maxWidth " + max);
        double expected = Math.min(max, Math.max(min, before + by));
        String limited = expected != before + by ? ", kept within " + limits(minWidth, maxWidth) : "";
        Locator cell = grid.headerCell(header);
        Locator handle = cell.locator(resize);
        cell.hover();   // some themes show the handle only on hover
        BoundingBox box = handle.count() > 0 ? handle.first().boundingBox() : null;
        if (box == null) {
            throw new AssertionError("The column '" + header + "' of " + grid.name()
                    + " has no resize handle: is it resizable?");
        }
        double x = box.x + box.width / 2;
        double y = box.y + box.height / 2;
        Page page = grid.page();
        double screenWidth = screenWidth(page);
        if (x + by < 0 || x + by > screenWidth) {
            // the browser sends no mouse moves outside its window, so the drag would stop at its edge
            throw new AssertionError("Cannot resize the column '" + header + "' of " + grid.name() + " by " + px(by)
                    + " px: its handle is at x " + Math.round(x) + ", so the drag would leave the " + Math.round(screenWidth)
                    + " px wide window");
        }
        // a drag that starts on selected text drags the text instead, and the grid gets no more mouse moves
        page.evaluate("() => window.getSelection()?.removeAllRanges()");
        page.mouse().move(x, y);
        page.mouse().down();
        page.mouse().move(x + by, y, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        page.mouse().up();

        if (!exact) {
            boolean wider = by > 0;
            BooleanSupplier changed = () -> wider
                    ? width(header) > before + WIDTH_TOLERANCE
                    : width(header) < before - WIDTH_TOLERANCE;
            if (!poll(changed, COLUMN_TIMEOUT)) {
                throw new AssertionError("The column '" + header + "' of " + grid.name() + " should be "
                        + (wider ? "wider" : "narrower") + " than " + px(before) + " px after resizing it by "
                        + px(by) + " px, but is " + px(width(header)) + " px: is it already at its "
                        + (wider ? "maxWidth" : "minWidth") + ", or held by flex?");
            }
            return new double[] {before, width(header)};
        }

        if (!poll(() -> Math.abs(width(header) - expected) <= WIDTH_TOLERANCE, COLUMN_TIMEOUT)) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " should be " + px(expected)
                    + " px wide (" + px(before) + " px resized by " + px(by) + limited + "), but is "
                    + px(width(header)) + " px: is the limit right? (" + limits(minWidth, maxWidth) + ")");
        }
        return new double[] {before, width(header)};
    }

    /**
     * Resizes several columns in turn, each by its own px (negative narrows), checked as
     * {@link #resize(String, double, Double, Double)} does without limits. Resizes all, then fails once, naming every column that went wrong.
     * Returns each column's [before, after], by header.
     *
     * @example
     * For Header1 100 px wide and Header2 120 px wide,
     * resize(Map.of("Header1", 40, "Header2", -20)) returns
     * {Header1=[100, 140], Header2=[120, 100]}
     */
    public Map<String, double[]> resize(Map<String, Integer> byHeader) {
        Map<String, double[]> widths = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        byHeader.forEach((header, by) -> {
            try {
                widths.put(header, resize(header, by, null, null));
            } catch (AssertionError | IllegalArgumentException | PlaywrightException e) {
                failures.add(e.getMessage());
            }
        });
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of the " + byHeader.size() + " columns of " + grid.name()
                    + " were not resized:\n- " + String.join("\n- ", failures));
        }
        return widths;
    }

    /** Checks a column stops at maxWidth when dragged 50 px past it; returns [before, after]. */
    public double[] verifyMaxWidth(String header, double maxWidth) {
        double before = width(header);
        if (before > maxWidth + WIDTH_TOLERANCE) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " is " + px(before)
                    + " px wide, already more than its maxWidth of " + px(maxWidth) + " px");
        }
        return resize(header, Math.ceil(maxWidth - before) + PAST_LIMIT, null, maxWidth);
    }

    /** Checks a column stops at minWidth when dragged 50 px past it; returns [before, after]. */
    public double[] verifyMinWidth(String header, double minWidth) {
        double before = width(header);
        if (before < minWidth - WIDTH_TOLERANCE) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " is " + px(before)
                    + " px wide, already less than its minWidth of " + px(minWidth) + " px");
        }
        return resize(header, -(Math.ceil(before - minWidth) + PAST_LIMIT), minWidth, null);
    }
    private static double screenWidth(Page page) {
        ViewportSize viewport = page.viewportSize();
        if (viewport != null) return viewport.width;
        return ((Number) page.evaluate("() => innerWidth")).doubleValue();
    }

    private static String limits(Double minWidth, Double maxWidth) {
        List<String> parts = new ArrayList<>();
        if (minWidth != null) parts.add("minWidth " + px(minWidth) + " px");
        if (maxWidth != null) parts.add("maxWidth " + px(maxWidth) + " px");
        return String.join(" and ", parts);
    }

    /** Checks a condition every 100 ms until it holds or the time is up. */
    private boolean poll(BooleanSupplier condition, int timeoutMs) {
        return AgGridHelpers.poll(grid.page(), condition, timeoutMs);
    }

    /** A selector of ag-grid.json, or an error saying what the grid cannot do without it. */
    private String part(String name, String without) {
        return AgGridHelpers.part(grid, name, without);
    }
}
