package com.agenticqa.library.ui.aggrid;

import lombok.extern.slf4j.Slf4j;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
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
 * A grid's header filters: filter a column by a value and check it then shows only that value.
 * {@code pages.price().agGrid().waitUntilLoaded().filters().verify("Header 1", "Value A")}
 */
@Slf4j
public final class AgGridFilters {

    /** A filter's checkbox that ticks or unticks every value: AG Grid's "(Select All)". */
    private static final Pattern SELECT_ALL = Pattern.compile("select all", Pattern.CASE_INSENSITIVE);

    /** How {@link #SELECT_ALL} is named in failures. */
    private static final String SELECT_ALL_TEXT = "(Select All)";

    /** How long an open filter gets to react to a search. */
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

    /** A column's filter button, its header scrolled into view and hovered (some themes show it only then). */
    public Locator button(String header) {
        String button = part("headerFilterButton", "its columns have no filter button");
        Locator cell = grid.headerCell(header);
        waitAttached(cell, "the column '" + header + "' of " + grid.name());
        cell.scrollIntoViewIfNeeded();
        cell.hover();
        return cell.locator(button);
    }

    /**
     * Filters a column by one value and checks the column then shows only that value. The filter stays on, also when
     * the check fails: take it off with {@link #reset}. A filter already on this column is replaced; those of other
     * columns stay. Values are never healed: a missing one must fail.
     */
    public AgGridFilters verify(String header, String value) {
        String what = "the column '" + header + "' of " + grid.name();
        Locator popup = openFilter(header, what);
        try {
            Locator search = emptiedSearch(popup);
            Locator selectAll = selectAll(popup);
            if (selectAll != null) {
                // from all or part ticked: tick them all, then untick them all
                setTicked(selectAll, true, SELECT_ALL_TEXT);
                setTicked(selectAll, false, SELECT_ALL_TEXT);
            } else if (!isWholeWindow(popup)) {
                untickAll(popup);
            }
            Locator item = filterItem(popup, value);
            // a long list shows only the values that fit: the search box, or scrolling, shows the wanted one
            if (search != null && !item.isVisible()) {
                search.fill(value);
                untickFound(popup);
            }
            if (!visibleWithin(item, SETTLE_MS)) scrollTo(popup, item);
            waitForItem(popup, item, "the filter of " + what, value, search != null);
            setTicked(item, true, value);
            // a tree list groups the column's values (the year 2024 holds 22/03/2024): a cell need only hold the value
            boolean tree = (Boolean) item.evaluate("element => element.getAttribute('role') === 'treeitem'");
            verifyOnly(header, value, tree ? AgGridFilters::holdsWord : AgGrid::sameValue);
        } finally {
            closeFilter(header, popup);
        }
        return this;
    }

    /**
     * Takes a column's filter off, so it hides no rows: empties its search box and ticks "(Select All)", or unticks
     * every value if the filter has no "(Select All)". The filters of other columns stay.
     */
    public AgGridFilters reset(String header) {
        String what = "the column '" + header + "' of " + grid.name();
        Locator popup = openFilter(header, what);
        try {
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

    /** Closes an open filter, so the next one opened is the only one; what it filters by stays. */
    private void closeFilter(String header, Locator popup) {
        if (!filterItems(popup).first().isVisible() && filterSearch(popup) == null) return;
        Page page = grid.page();
        page.keyboard().press("Escape");
        String selector = AgGrid.partSelector("filterPopup");
        if (selector != null && !poll(() -> page.locator(selector).locator("visible=true").count() == 0, 2_000)) {
            log.warn("The filter of the column '{}' is still open after Escape", header);
        }
    }

    /** Opens a column's filter and returns where its values are: the newest filterPopup, else the whole window. */
    private Locator openFilter(String header, String what) {
        button(header).click();
        Page page = grid.page();
        Locator popup = filterPopup();
        if (visibleWithin(filterItems(popup).first(), COLUMN_TIMEOUT)) return popup;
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

    /** Checks a condition every 100 ms until it holds or the time is up. */
    private boolean poll(BooleanSupplier condition, int timeoutMs) {
        return AgGridHelpers.poll(grid.page(), condition, timeoutMs);
    }

    /** A selector of ag-grid.json, or an error saying what the grid cannot do without it. */
    private String part(String name, String without) {
        return AgGridHelpers.part(grid, name, without);
    }
}
