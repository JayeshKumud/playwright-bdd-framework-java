package com.agenticqa.library.ui.aggrid;

import lombok.extern.slf4j.Slf4j;
import com.agenticqa.library.ui.CommonActions;
import com.agenticqa.library.ui.aggrid.SortOrder.DateOrder;
import com.agenticqa.library.ui.aggrid.SortOrder.Direction;
import com.agenticqa.library.ui.aggrid.SortOrder.Kind;
import com.agenticqa.library.ui.aggrid.SortOrder.OutOfOrder;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.ViewportSize;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Checks on a grid's columns: shown, width and resize, filter, sorting; each failure names the column.
 * {@code pages.price().grid().waitUntilLoaded().actions().verifySorting(...)}
 */
@Slf4j
public final class GridActions {

    /** Allowed width difference after a resize, in px. */
    public static final double WIDTH_TOLERANCE = 1;

    /** How long to wait for each column, in ms. */
    private static final int COLUMN_TIMEOUT = 5_000;

    /** How far past a limit {@link #verifyMaxWidth} and {@link #verifyMinWidth} drag, in px. */
    private static final int PAST_LIMIT = 50;

    /** How many header clicks a sort may take: AG Grid goes none, ascending, descending, none. */
    private static final int SORT_CLICKS = 3;

    /** A filter's checkbox that ticks or unticks every value: AG Grid's "(Select All)". */
    private static final Pattern SELECT_ALL = Pattern.compile("select all", Pattern.CASE_INSENSITIVE);

    /** How {@link #SELECT_ALL} is named in failures. */
    private static final String SELECT_ALL_TEXT = "(Select All)";

    /** The line that starts a column's list of values in a sorting failure. */
    private static final String SHOWN_LIST = "Every value shown, top to bottom:";

    private final GridLibrary grid;

    /** @param grid the grid to act on */
    public GridActions(GridLibrary grid) {
        this.grid = grid;
    }

    // ---------------------------------------------------------------------------------------------------- columns

    /** Checks every column is shown (scrolled into view); fails once, naming all missing ones. */
    public GridActions verifyColumnsVisible(List<String> headers) {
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
    public double columnWidth(String header) {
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
     * resizeColumn("Header1", 100, null, null) returns [90, 150], as 150 is wider than 90;
     * resizeColumn("Header1", 100, null, 150.0) returns the same, as 90 + 100 kept within 150 is 150.
     * For Header1 already 150 px wide, resizeColumn("Header1", 100, null, null) fails: it cannot get any wider.
     */
    public double[] resizeColumn(String header, double by, Double minWidth, Double maxWidth) {
        boolean exact = minWidth != null || maxWidth != null;
        if (!exact && by == 0) {
            throw new IllegalArgumentException("Resize the column '" + header
                    + "' by more or less than 0 px: 0 leaves it as it is");
        }
        String resize = part("headerResize", "its columns cannot be resized");
        double before = columnWidth(header);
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
                    ? columnWidth(header) > before + WIDTH_TOLERANCE
                    : columnWidth(header) < before - WIDTH_TOLERANCE;
            if (!poll(changed, COLUMN_TIMEOUT)) {
                throw new AssertionError("The column '" + header + "' of " + grid.name() + " should be "
                        + (wider ? "wider" : "narrower") + " than " + px(before) + " px after resizing it by "
                        + px(by) + " px, but is " + px(columnWidth(header)) + " px: is it already at its "
                        + (wider ? "maxWidth" : "minWidth") + ", or held by flex?");
            }
            return new double[] {before, columnWidth(header)};
        }

        if (!poll(() -> Math.abs(columnWidth(header) - expected) <= WIDTH_TOLERANCE, COLUMN_TIMEOUT)) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " should be " + px(expected)
                    + " px wide (" + px(before) + " px resized by " + px(by) + limited + "), but is "
                    + px(columnWidth(header)) + " px: is the limit right? (" + limits(minWidth, maxWidth) + ")");
        }
        return new double[] {before, columnWidth(header)};
    }

    /**
     * Resizes several columns in turn, each by its own px (negative narrows), checked as
     * {@link #resizeColumn} does without limits. Resizes all, then fails once, naming every column that went wrong.
     * Returns each column's [before, after], by header.
     *
     * @example
     * For Header1 100 px wide and Header2 120 px wide,
     * resizeColumns(Map.of("Header1", 40, "Header2", -20)) returns
     * {Header1=[100, 140], Header2=[120, 100]}
     */
    public Map<String, double[]> resizeColumns(Map<String, Integer> byHeader) {
        Map<String, double[]> widths = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        byHeader.forEach((header, by) -> {
            try {
                widths.put(header, resizeColumn(header, by, null, null));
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
        double before = columnWidth(header);
        if (before > maxWidth + WIDTH_TOLERANCE) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " is " + px(before)
                    + " px wide, already more than its maxWidth of " + px(maxWidth) + " px");
        }
        return resizeColumn(header, Math.ceil(maxWidth - before) + PAST_LIMIT, null, maxWidth);
    }

    /** Checks a column stops at minWidth when dragged 50 px past it; returns [before, after]. */
    public double[] verifyMinWidth(String header, double minWidth) {
        double before = columnWidth(header);
        if (before < minWidth - WIDTH_TOLERANCE) {
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " is " + px(before)
                    + " px wide, already less than its minWidth of " + px(minWidth) + " px");
        }
        return resizeColumn(header, -(Math.ceil(before - minWidth) + PAST_LIMIT), minWidth, null);
    }

    /** A column's filter button, its header scrolled into view and hovered (some themes show it only then). */
    public Locator filterButton(String header) {
        String button = part("headerFilterButton", "its columns have no filter button");
        Locator cell = grid.headerCell(header);
        waitAttached(cell, "the column '" + header + "' of " + grid.name());
        cell.scrollIntoViewIfNeeded();
        cell.hover();
        return cell.locator(button);
    }

    // -------------------------------------------------------------------------------------------------- filtering

    /**
     * Filters a column by one value and checks the column then shows only that value, then resets the filter.
     * Values are never healed: a missing one must fail.
     */
    public GridActions verifyFilter(String header, String value) {
        String what = "the column '" + header + "' of " + grid.name();
        Locator popup = openFilter(header, what);
        Locator item = filterItem(popup, value);
        Locator selectAll = filterItem(popup, SELECT_ALL).count() > 0 ? filterItem(popup, SELECT_ALL) : null;
        Locator search = filterSearch(popup);
        try {
            if (selectAll != null) {
                // from all or part ticked: tick them all, then untick them all
                setTicked(selectAll, true, SELECT_ALL_TEXT);
                setTicked(selectAll, false, SELECT_ALL_TEXT);
            }
            // a long list shows only the values that fit: the search box shows the wanted one
            if (search != null) search.fill(value);
            waitForItem(popup, item, "the filter of " + what, value, search != null);
            setTicked(item, true, value);
            // a tree list groups the column's values (the year 2024 holds 22/03/2024): a cell need only hold the value
            boolean tree = (Boolean) item.evaluate("element => element.getAttribute('role') === 'treeitem'");
            verifyOnly(header, value, tree ? GridActions::holdsWord : GridLibrary::sameValue);
        } finally {
            try {
                undoFilter(header, item, selectAll, search);
            } catch (RuntimeException | AssertionError e) {
                // a failure here must not hide the check's own
                log.warn("Could not clear the filter of {}: {}", what, firstLine(e));
            }
        }
        return this;
    }

    /** Checks each column's filter as {@link #verifyFilter}; fails once at the end, naming every failure. */
    public GridActions verifyFilters(Map<String, String> columns) {
        if (columns.isEmpty()) throw new IllegalArgumentException("verifyFilters needs at least one column and value");
        List<String> failures = new ArrayList<>();
        columns.forEach((header, value) -> {
            try {
                verifyFilter(header, value);
            } catch (RuntimeException | AssertionError e) {
                failures.add("- " + header + " = " + SortOrder.quoted(value) + ": " + firstLine(e));
            }
        });
        if (!failures.isEmpty()) {
            throw new AssertionError("Filtering failed in " + failures.size() + " of " + columns.size()
                    + " columns of " + grid.name() + ":\n" + String.join("\n", failures));
        }
        return this;
    }

    /**
     * Waits until every row's cell in the column matches the value (by {@code matches}), and the column shows at
     * least one row; fails naming what it shows.
     */
    private void verifyOnly(String header, String value, BiPredicate<String, String> matches) {
        String what = "the column '" + header + "' of " + grid.name();
        String[] last = {""};
        boolean only = poll(() -> {
            List<String> values = grid.columnValues(header).stream().filter(v -> !v.isBlank()).toList();
            List<String> others = values.stream().filter(v -> !matches.test(v, value)).toList();
            if (values.isEmpty()) {
                last[0] = what + " shows no rows after filtering by " + SortOrder.quoted(value);
            } else if (!others.isEmpty()) {
                String listed = new LinkedHashSet<>(others).stream().limit(5).map(SortOrder::quoted)
                        .collect(Collectors.joining(", "));
                last[0] = what + " shows other values after filtering by " + SortOrder.quoted(value) + ": " + listed
                        + " (" + others.size() + " of " + values.size() + " rows)";
            } else {
                last[0] = "";
            }
            return last[0].isEmpty();
        }, COLUMN_TIMEOUT);
        if (!only) throw new AssertionError(last[0]);
    }

    /** Waits for the value in an open filter; fails naming what the filter shows instead. */
    @SuppressWarnings("unchecked")
    private void waitForItem(Locator popup, Locator item, String filter, String value, boolean searched) {
        try {
            item.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(COLUMN_TIMEOUT));
        } catch (PlaywrightException missing) {
            // each value's text as shown: a checkbox's label, else the tree item's or option's own text
            List<String> texts = (List<String>) filterItems(popup).evaluateAll(
                    "items => items.map(item => (item.labels?.[0] ?? item).innerText)");
            List<String> shown = texts.stream().map(String::trim).filter(n -> !n.isEmpty()).distinct().limit(15)
                    .map(SortOrder::quoted).toList();
            throw new AssertionError(filter + " has no value '" + value + "'" + (searched ? " after searching for it" : "")
                    + (shown.isEmpty() ? "" : "; it shows: " + String.join(", ", shown)));
        }
    }

    /** Puts a column's filter back and closes it, opening it again if it closed. */
    private void undoFilter(String header, Locator checkbox, Locator selectAll, Locator search) {
        Locator opened = selectAll != null ? selectAll : search != null ? search : checkbox;
        if (!opened.isVisible()) filterButton(header).click();
        if (search != null && !search.inputValue().isEmpty()) search.fill("");
        if (selectAll != null) setTicked(selectAll, true, SELECT_ALL_TEXT);
        else if (checkbox.isVisible()) setTicked(checkbox, false, "the value");
        Page page = grid.page();
        page.keyboard().press("Escape");
        // closed, so the next column's filter is the only one open
        String selector = GridLibrary.partSelector("filterPopup");
        if (selector != null && !poll(() -> page.locator(selector).locator("visible=true").count() == 0, 2_000)) {
            log.warn("The filter of the column '{}' is still open after Escape", header);
        }
    }

    /** Opens a column's filter and returns where its values are: the newest filterPopup, else the whole window. */
    private Locator openFilter(String header, String what) {
        filterButton(header).click();
        Page page = grid.page();
        Locator popup = filterPopup();
        if (visibleWithin(filterItems(popup).first(), COLUMN_TIMEOUT)) return popup;
        String selector = GridLibrary.partSelector("filterPopup");
        int onScreen = selector == null ? 0 : page.locator(selector).locator("visible=true").count();
        Locator window = page.locator(":root");
        // the values may sit outside the filterPopup element: look on the whole window
        if (selector != null && visibleWithin(filterItems(window).first(), 2_000)) {
            log.warn("The filter of {} shows no checkbox inside '{}' ({} on screen): looking on the whole window",
                    what, selector, onScreen);
            return window;
        }
        throw new AssertionError("The filter of " + what + " opens, showing its values: none on screen (no checkbox,"
                + " tree item or option)" + (selector == null ? ""
                : "; '" + selector + "' (filterPopup) matches " + onScreen + " element(s) on screen"));
    }

    /** An open filter's search box (filterSearch), or null if it has none shown. */
    private Locator filterSearch(Locator popup) {
        String selector = GridLibrary.partSelector("filterSearch");
        if (selector == null) return null;
        Locator search = popup.locator(selector).first();
        return search.isVisible() ? search : null;
    }

    /** Where a filter's values are: the filterPopup on screen (the newest), else the whole window. */
    private Locator filterPopup() {
        Page page = grid.page();
        String popup = GridLibrary.partSelector("filterPopup");
        return popup == null ? page.locator(":root") : page.locator(popup).locator("visible=true").last();
    }

    /**
     * Returns a filter's values on screen: checkboxes, tree items (a tree list filter) and options (a list), in the
     * order they show.
     */
    private static Locator filterItems(Locator where) {
        return where.getByRole(AriaRole.CHECKBOX)
                .or(where.getByRole(AriaRole.TREEITEM))
                .or(where.getByRole(AriaRole.OPTION))
                .locator("visible=true");
    }

    /**
     * Returns the first filter value on screen whose text is {@code name} (a String: the whole text, spaces at the
     * ends aside; or a Pattern): the tree item or option showing that text, or the checkbox labelled with it. Found
     * by the text people see, not by the accessible name: AG Grid adds "Filter Value" to that name (its tree item
     * 2024 is named "2024 Filter Value").
     *
     * <p>For a tree list filter showing 2023 and 2024, {@code filterItem(popup, "2024")} returns the tree item 2024.
     */
    private static Locator filterItem(Locator where, Object name) {
        Locator rows = where.getByRole(AriaRole.TREEITEM).or(where.getByRole(AriaRole.OPTION));
        Locator.GetByRoleOptions checkbox = new Locator.GetByRoleOptions();
        Locator text;
        Pattern wholeText;
        if (name instanceof Pattern pattern) {
            wholeText = pattern;
            text = where.page().getByText(pattern);
            checkbox.setName(pattern);
        } else {
            String value = (String) name;
            wholeText = Pattern.compile("^\\s*" + escapeRegExp(value) + "\\s*$");
            text = where.page().getByText(value, new Page.GetByTextOptions().setExact(true));
            checkbox.setName(value).setExact(true);
        }
        return rows.filter(new Locator.FilterOptions().setHasText(wholeText))
                .or(rows.filter(new Locator.FilterOptions().setHas(text)))
                .or(where.getByRole(AriaRole.CHECKBOX, checkbox))
                .locator("visible=true")
                .first();
    }

    /**
     * Returns the text with every regular expression character escaped, so a Pattern matches it as it is. Not
     * Pattern.quote: its \Q...\E does not work in the browser, where Playwright runs the Pattern.
     */
    private static String escapeRegExp(String text) {
        return text.replaceAll("[.*+?^${}()|\\[\\]\\\\]", "\\\\$0");
    }

    /**
     * Returns whether a cell holds the value as a whole word: not inside a longer number or word.
     *
     * <p>For the value 2024, {@code holdsWord("22/03/2024", "2024")} returns true and
     * {@code holdsWord("12024", "2024")} returns false.
     */
    private static boolean holdsWord(String cell, String value) {
        return Pattern.compile("(^|[^\\p{L}\\p{N}])" + Pattern.quote(value.trim()) + "($|[^\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(cell).find();
    }

    /**
     * Ticks a filter value (on true) or unticks it (on false), clicking it only if it is not that way yet, and waits
     * until it is.
     *
     * <p>For the tree item (Select All), all its values ticked, {@code setTicked(selectAll, false, "(Select All)")}
     * clicks the checkbox inside it, then waits until it is unticked.
     *
     * @throws AssertionError naming the value, if the click does not tick or untick it
     */
    private void setTicked(Locator item, boolean on, String name) {
        if (isTicked(item) != on) toggle(item);
        if (!poll(() -> isTicked(item) == on, COLUMN_TIMEOUT)) {
            throw new AssertionError(SortOrder.quoted(name) + " is not " + (on ? "ticked" : "unticked")
                    + " in the filter after a click");
        }
    }

    /**
     * Ticks or unticks a filter value with one click: on the checkbox inside it if it has one (AG Grid's tree item
     * holds a checkbox labelled "Press SPACE to toggle", and only that ticks it), else on the value itself. A
     * checkbox AG Grid hides behind its own tick mark gets the click event directly.
     */
    private static void toggle(Locator item) {
        Locator inner = item.getByRole(AriaRole.CHECKBOX).first();
        if (inner.count() == 0) item.click();
        else if (inner.isVisible()) inner.click();
        else inner.dispatchEvent("click");
    }

    /** Whether a filter value is ticked (false when only some of its values are). */
    private static boolean isTicked(Locator item) {
        return (Boolean) item.evaluate("""
                element => {
                  const box = element.matches("input[type='checkbox'], [role='checkbox']")
                      ? element
                      : (element.querySelector("input[type='checkbox'], [role='checkbox']") ?? element);
                  if (box instanceof HTMLInputElement && box.type === 'checkbox') return box.checked && !box.indeterminate;
                  const state = box.getAttribute('aria-checked') ?? element.getAttribute('aria-selected');
                  return state === 'true';
                }""");
    }

    // ---------------------------------------------------------------------------------------------------- sorting

    /** Clicks a column's header until it is sorted that way (by aria-sort if present, else its values); 3 tries. */
    public GridActions sortColumn(String header, Direction direction, Kind kind, DateOrder order) {
        Locator cell = grid.headerCell(header);
        CommonActions.assertVisible(cell, "the column '" + header + "' of " + grid.name());
        String label = GridLibrary.partSelector("headerLabel");
        Locator target = label == null ? cell : cell.locator(label).first();
        List<String> seen = new ArrayList<>();
        for (int click = 0; click < SORT_CLICKS; click++) {
            if (isSorted(header, direction, kind, order)) return this;
            target.click();
            String state = cell.getAttribute("aria-sort");
            seen.add(state == null ? "no aria-sort" : state);
            // the grid sorts after the click: wait a moment for its state
            poll(() -> isSorted(header, direction, kind, order), 2_000);
        }
        if (isSorted(header, direction, kind, order)) return this;
        throw new AssertionError("Could not sort the column '" + header + "' of " + grid.name() + " "
                + direction.fullName() + ": after " + SORT_CLICKS + " clicks on its header it was " + seen
                + ". Is the column sortable?");
    }

    /**
     * Checks a column's values are sorted that way, top to bottom; equal values may be in any order, empty cells
     * are skipped. The failure names the first pair out of order.
     */
    public GridActions verifySorted(String header, Direction direction, Kind kind, DateOrder order) {
        String what = "the column '" + header + "' of " + grid.name();
        String[] last = {""};
        Object[] lastState = new Object[3];   // values, kind, out of order
        boolean sorted = poll(() -> {
            List<String> values = grid.columnValues(header).stream().filter(v -> !v.isBlank()).toList();
            if (values.size() < 2) {
                last[0] = what + " shows " + values.size() + " value(s): at least two are needed to check sorting";
                lastState[1] = null;
                return false;
            }
            Kind used = kind != null ? kind : SortOrder.detectKind(values, order);
            OutOfOrder wrong;
            try {
                wrong = SortOrder.firstOutOfOrder(values, direction, used, order);
            } catch (IllegalArgumentException notOfKind) {
                last[0] = what + " has a value that is not a " + used.name().toLowerCase() + ": " + notOfKind.getMessage();
                lastState[1] = null;
                return false;
            }
            lastState[0] = values;
            lastState[1] = used;
            lastState[2] = wrong;
            last[0] = wrong == null ? "" : what + " is not sorted " + direction.fullName() + " (as "
                    + used.name().toLowerCase() + "s): value " + wrong.position() + " " + shown(wrong.first(), used, order)
                    + " comes before " + shown(wrong.second(), used, order)
                    + (kind != null ? "" : notRead(values, used, order));
            return wrong == null;
        }, 5_000);
        if (sorted) return this;
        if (lastState[1] == null) throw new AssertionError(last[0]);
        @SuppressWarnings("unchecked")
        String list = shownList((List<String>) lastState[0], (Kind) lastState[1], order, (OutOfOrder) lastState[2]);
        log.error("{} {}, compared as {}s. {}", what, direction.fullName(), lastState[1], list);
        throw new AssertionError(last[0] + "\n" + list);
    }

    /**
     * Sorts each column ascending then descending and checks both; fails once at the end. A null kind is worked
     * out from the values; use a LinkedHashMap to keep the order.
     */
    public GridActions verifySorting(Map<String, Kind> columns, DateOrder order) {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, Kind> column : columns.entrySet()) {
            for (Direction direction : SortOrder.directions()) {
                try {
                    sortColumn(column.getKey(), direction, column.getValue(), order);
                    verifySorted(column.getKey(), direction, column.getValue(), order);
                } catch (RuntimeException | AssertionError e) {
                    String message = e.getMessage() == null ? e.toString() : e.getMessage();
                    String shown = message.contains(SHOWN_LIST) ? message : firstLine(e);
                    failures.add("- " + column.getKey() + " " + direction.fullName() + ": " + shown.replace("\n", "\n  "));
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError("Sorting failed in " + failures.size() + " of "
                    + columns.size() * SortOrder.directions().size() + " checks of " + grid.name() + ":\n"
                    + String.join("\n", failures));
        }
        return this;
    }

    /** {@link #verifySorting(Map, DateOrder)} with every kind worked out from the values. */
    public GridActions verifySorting(List<String> headers) {
        Map<String, Kind> columns = new LinkedHashMap<>();
        headers.forEach(header -> columns.put(header, null));
        return verifySorting(columns, null);
    }

    /** Whether the column is sorted that way now: its aria-sort if it has one, else its values. */
    private boolean isSorted(String header, Direction direction, Kind kind, DateOrder order) {
        String state = grid.headerCell(header).getAttribute("aria-sort");
        if (state != null) return state.equals(direction.fullName());
        List<String> values = grid.columnValues(header).stream().filter(v -> !v.isBlank()).toList();
        if (values.size() < 2) return false;
        Kind used = kind != null ? kind : SortOrder.detectKind(values, order);
        try {
            return SortOrder.firstOutOfOrder(values, direction, used, order) == null;
        } catch (IllegalArgumentException notOfKind) {
            return false;
        }
    }

    /** A value whole, with what a date or a time was read as. */
    private static String shown(String value, Kind kind, DateOrder order) {
        String read = SortOrder.readAs(kind, value, order);
        return SortOrder.quoted(value) + (read == null ? "" : " (read as " + read + ")");
    }

    /** A column's values as a numbered list for a sorting failure, the two out of order marked. */
    private static String shownList(List<String> values, Kind kind, DateOrder order, OutOfOrder wrong) {
        StringBuilder list = new StringBuilder(SHOWN_LIST);
        for (int i = 0; i < values.size(); i++) {
            boolean marked = wrong != null && (i + 1 == wrong.position() || i == wrong.position());
            list.append("\n  ").append(i + 1).append(". ").append(shown(values.get(i), kind, order))
                    .append(marked ? "   <- out of order" : "");
        }
        return list.toString();
    }

    /** The values that kept a mostly-date column from being compared as dates, else an empty string. */
    private static String notRead(List<String> values, Kind kind, DateOrder order) {
        if (kind == Kind.NUMBER || kind == Kind.DATE || kind == Kind.TIME) return "";
        for (Kind tried : new Kind[] {Kind.DATE, Kind.TIME}) {
            List<String> not = values.stream()
                    .filter(v -> tried == Kind.DATE ? SortOrder.asDate(v, order) == null : SortOrder.asTime(v) == null)
                    .toList();
            if (!not.isEmpty() && not.size() * 2 <= values.size()) {
                String listed = not.stream().limit(5).map(SortOrder::quoted).collect(Collectors.joining(", "));
                String more = not.size() > 5 ? " and " + (not.size() - 5) + " more" : "";
                return ". Not compared as " + tried.name().toLowerCase() + "s: " + not.size() + " of " + values.size()
                        + " values " + (not.size() == 1 ? "is" : "are") + " not one: " + listed + more;
            }
        }
        return "";
    }

    // ---------------------------------------------------------------------------------------------------- helpers

    /** A selector of grid.json, or an error saying what the grid cannot do without it. */
    private String part(String name, String without) {
        String selector = GridLibrary.partSelector(name);
        if (selector == null) {
            throw new AssertionError("locators/grid.json has no '" + name + "' for " + grid.name() + ": " + without);
        }
        return selector;
    }

    private static void waitAttached(Locator element, String what) {
        try {
            element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED).setTimeout(COLUMN_TIMEOUT));
        } catch (PlaywrightException missing) {
            throw new AssertionError(what + " is not shown within " + COLUMN_TIMEOUT + " ms");
        }
    }

    private static boolean visibleWithin(Locator element, int timeoutMs) {
        try {
            element.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(timeoutMs));
            return true;
        } catch (PlaywrightException notShown) {
            return false;
        }
    }

    /** Checks a condition every 100 ms until it holds or the time is up. */
    private boolean poll(BooleanSupplier condition, int timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (condition.getAsBoolean()) return true;
            if (System.currentTimeMillis() >= end) return false;
            grid.page().waitForTimeout(100);
        }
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

    /** A width for messages: 80, or 80.5. */
    private static String px(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format("%.1f", value);
    }

    private static String firstLine(Throwable e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        return message.lines().findFirst().orElse("");
    }
}
