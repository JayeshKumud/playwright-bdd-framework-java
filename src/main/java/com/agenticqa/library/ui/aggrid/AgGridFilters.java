package com.agenticqa.library.ui.aggrid;

import com.agenticqa.config.Config;
import lombok.extern.slf4j.Slf4j;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.agenticqa.library.ui.aggrid.AgGridHelpers.COLUMN_TIMEOUT;
import static com.agenticqa.library.ui.aggrid.AgGridHelpers.firstLine;
import static com.agenticqa.library.ui.aggrid.AgGridHelpers.visibleWithin;
import static com.agenticqa.library.ui.aggrid.AgGridHelpers.waitAttached;

/**
 * A grid's column filters: filter a column by a value and check it then shows only that value.
 * {@code pages.price().agGrid().waitUntilLoaded().filters().verify("Header 1", "Value A")}
 *
 * <p>A grid with a "Filters" button in its side bar is filtered in that side panel: the panel is opened, the column
 * expanded in it, and the panel closed again before the grid is read. Any other grid is filtered by the filter buttons
 * in its column headers. The methods are the same for both.
 *
 * <p>Both kinds of filter work: a list of values to tick, and a text filter (an operator such as Contains or Equals, and
 * a "Filter..." box to type in). {@link #verify} and {@link #reset} see which one the column has.
 */
@Slf4j
public final class AgGridFilters {

    /** A filter's checkbox that ticks or unticks every value: AG Grid's "(Select All)". */
    private static final Pattern SELECT_ALL = Pattern.compile("select all", Pattern.CASE_INSENSITIVE);

    /** How {@link #SELECT_ALL} is named in failures. */
    private static final String SELECT_ALL_TEXT = "(Select All)";

    /** CSS: a filter's checkboxes. */
    private static final String CHECKBOXES = "input[type='checkbox'], [role='checkbox']";

    /** CSS: a filter's values that are not plain checkboxes: a tree list's items and a list's options. */
    private static final String ROWS = "[role='treeitem'], [role='option']";

    /** The operator of a text filter that leaves only the value itself. */
    private static final String EQUALS = "Equals";

    /** How long an open filter gets to react to a search, or the grid to a typed value. */
    private static final int SETTLE_MS = 700;

    /** How long a filter's list gets to draw its values after each scroll. */
    private static final int DRAWN_MS = 150;

    /**
     * JavaScript (popup, fromTop): scrolls the filter's list to its top, or down by most of its height; false if there
     * is no list to scroll or it was at its end already.
     */
    private static final String SCROLL_LIST = """
            (popup, fromTop) => {
              const list = [popup, ...popup.querySelectorAll('*')].find(e => e.clientHeight > 0
                  && e.scrollHeight > e.clientHeight + 1 && /auto|scroll/.test(getComputedStyle(e).overflowY));
              if (!list) return false;
              const before = list.scrollTop;
              list.scrollTop = fromTop ? 0 : before + Math.max(list.clientHeight * 0.8, 1);
              return fromTop || list.scrollTop > before;
            }""";

    private final AgGrid grid;

    /** @param grid the grid whose filters these are */
    AgGridFilters(AgGrid grid) {
        this.grid = grid;
    }

    /**
     * What opens a column's filter when clicked: in a grid with a Filters side panel, the arrow next to the column's
     * name in that panel (the panel is opened first); else the filter button in the column's header, the header
     * scrolled into view and hovered (some themes show the button only then).
     */
    public Locator button(String header) {
        if (filteredInPanel(header)) {
            setPanelOpen(true);
            Locator column = panelColumn(header);
            waitAttached(column, "the column '" + header + "' in the Filters side panel of " + grid.name());
            return column.locator(part("filterPanelArrow", "its side panel cannot expand a column"));
        }
        String button = part("headerFilterButton", "its columns have no filter button");
        Locator cell = grid.headerCell(header);
        waitAttached(cell, "the column '" + header + "' of " + grid.name());
        cell.scrollIntoViewIfNeeded();
        cell.hover();
        if (cell.locator(button).count() == 0) {
            List<String> sideButtons = grid.root().locator(".ag-side-buttons button").allInnerTexts().stream()
                    .map(String::trim).toList();
            throw new AssertionError("The column '" + header + "' of " + grid.name() + " has no filter button after " + Config.getAssertionMs()
                    + " ms, on " + grid.page().url() + ": its header has no '" + button + "' (headerFilterButton of ag-grid.json), and the grid's side bar has no"
                    + " Filters button (filterPanelButton; " + (sideButtons.isEmpty() ? "it has no side bar"
                    : "its buttons: " + sideButtons) + ")");
        }
        return cell.locator(button);
    }

    /**
     * Filters a column by one value, closes the filter (and the side panel it is in, if any), and checks the column
     * then shows only that value. The filter stays on, also when
     * the check fails: take it off with {@link #reset}. A filter already on this column is replaced; those of other
     * columns stay. Values are never healed: a missing one must fail.
     *
     * <p>A text filter is cleared, set to "Equals" and given the value. If it does not offer "Equals", its operator
     * stays as it is (such as Contains) and the cells need only contain the value.
     */
    public AgGridFilters verify(String header, String value) {
        String what = "the column '" + header + "' of " + grid.name();
        Locator popup = openFilter(header, what);
        BiPredicate<String, String> matches;
        try {
            if (isTextFilter(popup)) {
                matches = typeValue(popup, value, what) ? AgGrid::sameValue : AgGridFilters::containsText;
            } else {
                matches = tickOnly(popup, value, what);
            }
        } finally {
            closeFilter(header, popup);
        }
        verifyOnly(header, value, matches);
        return this;
    }

    /**
     * Ticks only this value in an open filter's list: clicks Clear if the filter has it, unticks every value, searches
     * for the value and ticks it. Returns how a cell is compared with it.
     */
    private BiPredicate<String, String> tickOnly(Locator popup, String value, String what) {
        Locator search = emptiedSearch(popup);
        boolean cleared = clickClear(popup);
        Locator selectAll = selectAll(popup);
        if (selectAll != null) {
            // Clear ticks every value, perhaps a moment later: wait for it, as a click before it would be undone
            if (cleared) poll(() -> isTicked(selectAll), SETTLE_MS);
            // all ticked, then none; before the search, as after it (Select All) is only the values found
            setTicked(selectAll, true, SELECT_ALL_TEXT);
            setTicked(selectAll, false, SELECT_ALL_TEXT);
        } else if (!isWholeWindow(popup)) {
            untickAll(popup);
        }
        Locator item = filterItem(popup, value);
        // a long list shows only the values that fit: the search box, or scrolling, shows the wanted one
        if (search != null && (hasPanel() || !item.isVisible())) {
            search.fill(value);
            untickFound(popup);
        }
        if (!visibleWithin(item, SETTLE_MS)) scrollTo(popup, item);
        waitForItem(popup, item, "the filter of " + what, value, search != null);
        setTicked(item, true, value);
        // a tree list groups the column's values (the year 2024 holds 22/03/2024): a cell need only hold the value
        boolean tree = (Boolean) item.evaluate("element => element.getAttribute('role') === 'treeitem'");
        return tree ? AgGridFilters::holdsWord : AgGrid::sameValue;
    }

    /** Whether an open filter is a text filter: it has an operator, and no list of values. */
    private static boolean isTextFilter(Locator popup) {
        return operator(popup).isVisible() && !filterItems(popup).first().isVisible();
    }

    /** An open text filter's operator dropdown (the first: a second condition has its own). */
    private static Locator operator(Locator popup) {
        String selector = AgGrid.partSelector("filterOperator");
        return popup.locator(selector == null ? ":not(*)" : selector).first();
    }

    /** What an open filter shows once it is ready: a value to tick, or a text filter's operator. */
    private static Locator filterContent(Locator popup) {
        String operator = AgGrid.partSelector("filterOperator");
        return popup.locator(CHECKBOXES + ", " + ROWS + (operator == null ? "" : ", " + operator))
                .locator("visible=true").first();
    }

    /**
     * Clears an open text filter, chooses "Equals" and types the value; the grid filters a moment later.
     *
     * @return true if the filter is on "Equals", false if it does not offer it and kept its operator
     */
    private boolean typeValue(Locator popup, String value, String what) {
        // Clear first: an operator such as Blank hides the box to type in
        if (clickClear(popup)) grid.page().waitForTimeout(DRAWN_MS);
        boolean equals = chooseEquals(popup);
        Locator box = textBox(popup);
        if (!visibleWithin(box, COLUMN_TIMEOUT)) {
            throw new AssertionError("The filter of " + what + " shows no box to type '" + value + "' in");
        }
        // a number box takes no thousands separators
        box.fill("number".equals(box.getAttribute("type")) ? value.replace(",", "") : value);
        return equals;
    }

    /** Sets an open text filter's operator to "Equals"; false, the operator unchanged, if it is not offered. */
    private boolean chooseEquals(Locator popup) {
        Locator operator = operator(popup);
        if (EQUALS.equals(operator.innerText().trim())) return true;
        operator.click();
        Locator options = grid.page().locator(part("filterOperatorOption", "its text filters have no operators"))
                .locator("visible=true");
        visibleWithin(options.first(), COLUMN_TIMEOUT);
        Locator equals = options.filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^\\s*" + EQUALS + "\\s*$"))).first();
        if (equals.count() == 0) {
            grid.page().keyboard().press("Escape");
            return false;
        }
        equals.click();
        return true;
    }

    private Locator textBox(Locator popup) {
        return popup.locator(part("filterText", "its text filters have no box to type in")).first();
    }

    private static boolean containsText(String cell, String value) {
        return cell.toLowerCase(Locale.ROOT).contains(value.trim().toLowerCase(Locale.ROOT));
    }

    /** Empties an open text filter, waits until the grid has taken that in, and puts its operator back with Clear. */
    private void emptyText(Locator popup) {
        Locator box = textBox(popup);
        if (box.isVisible() && !box.inputValue().isEmpty()) {
            // emptied by typing: in some versions Clear empties the box but leaves the grid filtered
            box.fill("");
            grid.page().waitForTimeout(SETTLE_MS);
        }
        clickClear(popup);
    }

    /**
     * Takes a column's filter off, so it hides no rows: empties its search box and ticks "(Select All)", or unticks
     * every value if the filter has no "(Select All)"; a text filter is emptied. The filters of other columns stay.
     *
     * <p>A list's "Clear" button is not used: in some grids (a plain AG Grid 34) it ticks every value but leaves the
     * grid filtered.
     */
    public AgGridFilters reset(String header) {
        String what = "the column '" + header + "' of " + grid.name();
        Locator popup = openFilter(header, what);
        try {
            if (isTextFilter(popup)) {
                emptyText(popup);
                return this;
            }
            emptiedSearch(popup);
            Locator selectAll = selectAll(popup);
            if (selectAll != null) {
                setTicked(selectAll, true, SELECT_ALL_TEXT);
            } else if (!isWholeWindow(popup)) {
                untickAll(popup);
            } else {
                throw new AssertionError("Cannot reset the filter of " + what + ": it has no " + SELECT_ALL_TEXT
                        + " and is not inside 'filterPopup' of ag-grid.json, so its values cannot be told from the"
                        + " window's other checkboxes");
            }
        } finally {
            closeFilter(header, popup);
        }
        return this;
    }

    /**
     * Checks each column's filter on its own: {@link #verify(String, String)}, then {@link #reset}, so no filter is
     * left on. Fails once at the end, naming every failure.
     */
    public AgGridFilters verify(Map<String, String> columns) {
        if (columns.isEmpty()) throw new IllegalArgumentException("Filtering needs at least one column and value");
        List<String> failures = new ArrayList<>();
        columns.forEach((header, value) -> {
            try {
                verify(header, value);
            } catch (RuntimeException | AssertionError e) {
                failures.add("- " + header + " = " + SortOrder.quoted(value) + ": " + firstLine(e));
            }
            try {
                reset(header);
            } catch (RuntimeException | AssertionError e) {
                // a failure here must not hide the check's own
                log.warn("Could not reset the filter of the column '{}': {}", header, firstLine(e));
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
        Locator cell = grid.headerCell(header);
        waitAttached(cell, what);
        cell.scrollIntoViewIfNeeded();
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

    /**
     * Unticks the values a search found, when typing ticked them: some grids filter while you type, by every value that
     * holds the text (Item, ItemX and Item-2 for "Item").
     */
    private void untickFound(Locator popup) {
        Locator selectAll = selectAll(popup);
        Locator first = selectAll != null ? selectAll : filterItems(popup).first();
        if (!poll(() -> first.count() > 0 && isTicked(first), SETTLE_MS)) return;
        if (selectAll != null) {
            setTicked(selectAll, false, SELECT_ALL_TEXT);
        } else if (!isWholeWindow(popup)) {
            untickAll(popup);
        }
    }

    /** Scrolls an open filter's list down from its top until the value is drawn, or to its end if it never is. */
    private void scrollTo(Locator popup, Locator item) {
        if (isWholeWindow(popup)) return;
        boolean fromTop = true;
        while (!item.isVisible() && (Boolean) popup.evaluate(SCROLL_LIST, fromTop)) {
            fromTop = false;
            grid.page().waitForTimeout(DRAWN_MS);
        }
    }

    /** The "(Select All)" of an open filter, or null if it has none. */
    private static Locator selectAll(Locator popup) {
        Locator selectAll = filterItem(popup, SELECT_ALL);
        return selectAll.count() > 0 ? selectAll : null;
    }

    /** An open filter's search box, emptied so that the filter lists every value, or null if it has none. */
    private Locator emptiedSearch(Locator popup) {
        Locator search = filterSearch(popup);
        if (search != null && !search.inputValue().isEmpty()) search.fill("");
        return search;
    }

    /** Unticks every ticked value of an open filter. */
    private void untickAll(Locator popup) {
        Locator items = filterItems(popup);
        for (int i = 0; i < items.count(); i++) setTicked(items.nth(i), false, "a value");
    }

    /** Whether the filter's values are looked for on the whole window ({@link #openFilter}), with other checkboxes. */
    private static boolean isWholeWindow(Locator popup) {
        return (Boolean) popup.evaluate("element => element === document.documentElement");
    }

    /** Whether the grid is filtered in a side panel: its side bar has a "Filters" button. */
    private boolean hasPanel() {
        String selector = AgGrid.partSelector("filterPanelButton");
        return selector != null && grid.root().locator(selector).count() > 0;
    }

    /**
     * Whether the column is filtered in the side panel, and not by a button in its header. Waits up to
     * ui.waits.assertionMs until the grid's loading overlay is gone and one of the two buttons is drawn, so a grid
     * that is still loading can be filtered without waiting for it first.
     *
     * @throws AssertionError if the grid is still loading after that time
     */
    private boolean filteredInPanel(String header) {
        String button = AgGrid.partSelector("headerFilterButton");
        boolean ready = poll(() -> !isLoading()
                && (hasPanel() || button != null && grid.headerCell(header).locator(button).count() > 0),
                Config.getAssertionMs());
        if (!ready && isLoading()) {
            throw new AssertionError("Cannot filter the column '" + header + "': " + grid.name()
                    + " was still loading after " + Config.getAssertionMs() + " ms, on " + grid.page().url());
        }
        return hasPanel();
    }

    private boolean isLoading() {
        String overlay = AgGrid.partSelector("loadingOverlay");
        return overlay != null && grid.root().locator(overlay).locator("visible=true").count() > 0;
    }

    /** Opens or closes the Filters side panel with its button in the side bar, if it is not that way yet. */
    private void setPanelOpen(boolean open) {
        Locator button = grid.root().locator(part("filterPanelButton", "it has no Filters side panel")).first();
        if (isExpanded(button) == open) return;
        button.click();
        if (!poll(() -> isExpanded(button) == open, COLUMN_TIMEOUT)) {
            throw new AssertionError("The Filters side panel of " + grid.name() + " is not " + (open ? "open" : "closed")
                    + " after a click on its button");
        }
    }

    /** A column's part of the Filters side panel: its name, and its filter once expanded. */
    private Locator panelColumn(String header) {
        return grid.root().locator(part("filterPanelColumn", "its side panel lists no columns")
                .replace("HEADER", header)).first();
    }

    /** Opens the side panel, expands the column in it and returns the column's part, once it shows values. */
    private Locator openPanelFilter(String header, String what) {
        try {
            Locator arrow = button(header);
            Locator column = panelColumn(header);
            if (!isExpanded(panelTitle(column))) arrow.click();
            boolean shown = visibleWithin(filterContent(column), SETTLE_MS);
            if (!shown) {
                // the panel keeps an earlier search, which may have found nothing
                emptiedSearch(column);
                shown = visibleWithin(filterContent(column), COLUMN_TIMEOUT);
            }
            if (shown) return column;
            throw new AssertionError("The filter of " + what + " shows no values in the Filters side panel within "
                    + COLUMN_TIMEOUT + " ms (no checkbox, tree item, option or text filter)");
        } catch (RuntimeException | AssertionError e) {
            closePanel(header);
            throw e;
        }
    }

    /**
     * Collapses the column in the side panel and closes the panel, so the whole grid shows again. Only logs a failure,
     * so that it does not hide the one of the check before it.
     */
    private void closePanel(String header) {
        try {
            Locator column = panelColumn(header);
            if (column.isVisible() && isExpanded(panelTitle(column))) button(header).click();
            setPanelOpen(false);
        } catch (RuntimeException | AssertionError e) {
            log.warn("Could not close the filter of the column '{}' in the side panel: {}", header, firstLine(e));
        }
    }

    private Locator panelTitle(Locator column) {
        return column.locator(part("filterPanelTitle", "its side panel cannot expand a column"));
    }

    private static boolean isExpanded(Locator element) {
        return "true".equals(element.getAttribute("aria-expanded"));
    }

    /** Clicks an open filter's "Clear" button; false if it has none. */
    private static boolean clickClear(Locator popup) {
        String selector = AgGrid.partSelector("filterClear");
        if (selector == null || isWholeWindow(popup)) return false;
        Locator clear = popup.locator(selector).first();
        if (!clear.isVisible()) return false;
        clear.click();
        return true;
    }

    /**
     * Closes an open filter, and the side panel it is in, so the next one opened is the only one; what it filters by
     * stays. Only logs a failure: this runs after the filtering, whose own error must not be hidden.
     */
    private void closeFilter(String header, Locator popup) {
        try {
            closeOpenFilter(header, popup);
        } catch (RuntimeException | AssertionError e) {
            log.warn("Could not close the filter of the column '{}': {}", header, firstLine(e));
        }
    }

    private void closeOpenFilter(String header, Locator popup) {
        if (hasPanel()) {
            closePanel(header);
            return;
        }
        if (!filterContent(popup).isVisible() && filterSearch(popup) == null) return;
        Page page = grid.page();
        page.keyboard().press("Escape");
        String selector = AgGrid.partSelector("filterPopup");
        if (selector != null && !poll(() -> page.locator(selector).locator("visible=true").count() == 0, 2_000)) {
            log.warn("The filter of the column '{}' is still open after Escape", header);
        }
    }

    /**
     * Opens a column's filter and returns where its values are: the column's part of the side panel, or for a header
     * filter the newest filterPopup, else the whole window.
     */
    private Locator openFilter(String header, String what) {
        if (filteredInPanel(header)) return openPanelFilter(header, what);
        button(header).click();
        Page page = grid.page();
        Locator popup = filterPopup();
        if (visibleWithin(filterContent(popup), COLUMN_TIMEOUT)) return popup;
        String selector = AgGrid.partSelector("filterPopup");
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
        String selector = AgGrid.partSelector("filterSearch");
        if (selector == null) return null;
        Locator search = popup.locator(selector).first();
        return search.isVisible() ? search : null;
    }

    /** Where a filter's values are: the filterPopup on screen (the newest), else the whole window. */
    private Locator filterPopup() {
        Page page = grid.page();
        String popup = AgGrid.partSelector("filterPopup");
        return popup == null ? page.locator(":root") : page.locator(popup).locator("visible=true").last();
    }

    /**
     * Returns a filter's values on screen: checkboxes, tree items (a tree list filter) and options (a list), in the
     * order they show.
     */
    private static Locator filterItems(Locator where) {
        return where.locator(CHECKBOXES + ", " + ROWS).locator("visible=true");
    }

    /**
     * Returns the first filter value on screen whose text is {@code name} (a String: the whole text, spaces at the
     * ends aside; or a Pattern): the tree item or option showing that text, or the checkbox labelled with it. Found
     * by the text people see, not by the accessible name: AG Grid adds "Filter Value" to that name (its tree item
     * 2024 is named "2024 Filter Value").
     *
     * <p>For a tree list filter showing 2023 and 2024, {@code filterItem(popup, "2024")} returns the tree item 2024.
     *
     * <p>Do not write this with {@code or} or {@code filter(has)}: each repeats the whole path to the filter, and for a
     * grid picked by column or container that makes Playwright's driver run out of memory ("Playwright connection
     * closed"). On the whole window the path is short, so there it is fine.
     */
    private static Locator filterItem(Locator where, Object name) {
        Locator.GetByRoleOptions named = new Locator.GetByRoleOptions();
        String shows;
        if (name instanceof Pattern pattern) {
            named.setName(pattern);
            shows = "contains(translate(normalize-space(.), 'SELECTA', 'selecta'), 'select all')";
        } else {
            named.setName((String) name).setExact(true);
            shows = "normalize-space(.) = " + xpathString(((String) name).trim().replaceAll("\\s+", " "));
        }
        Locator row = where.locator("xpath=.//*[@role='treeitem' or @role='option'][" + shows + " or .//*[" + shows + "]]");
        Locator checkbox = where.getByRole(AriaRole.CHECKBOX, named);
        Locator item;
        if (isWholeWindow(where)) item = row.or(checkbox);
        else item = where.locator(ROWS).locator("visible=true").count() > 0 ? row : checkbox;
        return item.locator("visible=true").first();
    }

    /** Returns the text as an XPath string; one with both kinds of quotes has to be put together by concat. */
    private static String xpathString(String text) {
        if (!text.contains("'")) return "'" + text + "'";
        if (!text.contains("\"")) return "\"" + text + "\"";
        return "concat('" + text.replace("'", "', \"'\", '") + "')";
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

    /** Checks a condition every 100 ms until it holds or the time is up. */
    private boolean poll(BooleanSupplier condition, int timeoutMs) {
        return AgGridHelpers.poll(grid.page(), condition, timeoutMs);
    }

    /** A selector of ag-grid.json, or an error saying what the grid cannot do without it. */
    private String part(String name, String without) {
        return AgGridHelpers.part(grid, name, without);
    }
}
