package com.agenticqa.library.ui.aggrid;

import com.agenticqa.library.ui.locators.LocatorRepository;
import com.agenticqa.library.ui.locators.PageElements;
import com.agenticqa.library.ui.UiAssertions;
import com.agenticqa.config.Config;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.WaitForSelectorState;
import org.testng.Assert;

import java.math.BigDecimal;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/**
 * The data grid of a window, its columns named by header text: {@code grid.rows(Map.of("Header 1", "Value A"))}.
 * Lookups stay inside one grid; with several grids pick one by column ({@code agGrid("...")}) or container ({@code gridIn}).
 */
public final class AgGrid {

    private static final String LOCATORS = "ag-grid";

    private final Page page;
    private final PageElements el;
    /** The grid this library works on: every lookup is inside it. */
    private final Locator root;
    /** "the grid", "the grid with the column 'Header 1'" or "the grid in 'firstGrid'", for messages. */
    private final String name;
    /** What {@link #waitUntilLoaded()} says when the choice finds several grids. */
    private final String severalGrids;

    /** The window's only grid; {@link #waitUntilLoaded()} fails clearly if there are several. */
    public AgGrid(Page page, Healer healer) {
        this.page = page;
        this.el = new PageElements(page, healer, LOCATORS);
        this.root = el.get("root");
        this.name = "the grid";
        this.severalGrids = "%d grids on %s: pick one by a column only it has, with the step 'I use the grid with"
                + " column \"<header>\"' or page.agGrid(\"<header>\"), or by its container, with the step 'I use the"
                + " grid in \"<locator field>\"' or page.agGridIn(\"<locator field>\")";
    }

    /**
     * The grid inside a container (or the grid element itself), for grids no column tells apart;
     * {@code containerName} names it in messages.
     */
    public AgGrid(Page page, Healer healer, Locator container, String containerName) {
        this.page = page;
        this.el = new PageElements(page, healer, LOCATORS);
        // the grid inside the container, or the container itself when its locator is the grid element
        this.root = container.locator(selector("root")).or(container.and(el.get("root")));
        this.name = "the grid in '" + containerName + "'";
        this.severalGrids = "%d grids in '" + containerName.replace("%", "%%")
                + "' on %s: make its locator match the element around one grid only";
    }

    /**
     * The window's grid with a column with this header; {@link #waitUntilLoaded()} fails if none or several have it.
     */
    public AgGrid(Page page, Healer healer, String column) {
        this.page = page;
        this.el = new PageElements(page, healer, LOCATORS);
        this.root = el.get("root").filter(new Locator.FilterOptions().setHas(el.get("headerCell", "HEADER", column)));
        this.name = "the grid with the column '" + column + "'";
        this.severalGrids = "%d grids have a '" + column.replace("%", "%%") + "' column on %s: pick the grid by a"
                + " column only it has, or by its container, with 'I use the grid in \"<locator field>\"' or"
                + " page.agGridIn(\"<locator field>\")";
    }

    /** Waits until the grid, its header and a row (or the no-rows message) are shown and the overlay is gone. */
    public AgGrid waitUntilLoaded() {
        UiAssertions.assertVisible(root.first(), name());
        int grids = root.count();
        if (grids > 1) {
            Assert.fail(severalGrids.formatted(grids, page.url()));
        }
        UiAssertions.assertVisible(el.within(root, "header"), "the header of " + name());
        try {
            el.within(root, "loadingOverlay").waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN).setTimeout(Config.getAssertionMs()));
        } catch (PlaywrightException stillLoading) {
            Assert.fail(name() + " was still loading after " + Config.getAssertionMs() + " ms, on " + page.url());
        }
        UiAssertions.assertVisible(el.within(root, "rowsOrNoRows").first(),
                "a row or the 'no rows' message of " + name());
        return this;
    }

    /** The grid element itself (AG Grid's .ag-root-wrapper), for anything this class has no method for. */
    public Locator root() {
        return root;
    }

    /** @return "the grid", "the grid with the column 'Header 1'" or "the grid in 'firstGrid'", for messages */
    public String name() {
        return name;
    }

    /** @return the window the grid is in */
    public Page page() {
        return page;
    }

    /** This grid's columns: shown, width, resize, min/max width ({@link AgGridColumns}). */
    public AgGridColumns columns() {
        return new AgGridColumns(this);
    }

    /** This grid's column filters, in its Filters side panel or its headers ({@link AgGridFilters}). */
    public AgGridFilters filters() {
        return new AgGridFilters(this);
    }

    /** This grid's sorting ({@link AgGridSorting}). */
    public AgGridSorting sorting() {
        return new AgGridSorting(this);
    }

    /** A column's header cell inside this grid, by its exact text (not waited for). */
    public Locator headerCell(String header) {
        return root.locator(selector("headerCell").replace("HEADER", header));
    }

    /** An optional ag-grid.json selector (headerResize, filterPopup ...), or null if absent. */
    public static String partSelector(String name) {
        LocatorRepository.Definition definition = LocatorRepository.page(LOCATORS).get(name);
        return definition == null ? null : definition.selector();
    }

    /** The col-id of a column, read from its header; fails if no header shows that text. */
    public String columnId(String header) {
        Locator headerCell = headerCell(header);
        UiAssertions.assertVisible(headerCell, "the column '" + header + "' of " + name());
        return headerCell.getAttribute("col-id");
    }

    /**
     * The cells of a column whose text, or input/textarea/dropdown value, is {@code value}; looks once, without
     * waiting (use {@link #contains} to wait).
     */
    public Locator cell(String header, String value) {
        return cellsAt(matchingCells(columnCells(header), value));
    }

    /** Every cell in the grid whose text or input value is {@code value}; looks once. */
    public Locator cellWithValue(String value) {
        return cellsAt(matchingCells(selector("row") + " " + selector("cell"), value));
    }

    /** True if a column shows the value (text or input), waiting up to ui.waits.assertionMs. */
    public boolean contains(String header, String value) {
        return waitForMatch(columnCells(header), value);
    }

    /**
     * Scrolls the grid down, from its top, until a row whose column shows the value is drawn: a long grid only has the
     * rows near the visible part in the page, so {@link #rows} cannot find one further down. Does not scroll if the row
     * is there already. If no row shows the value, the grid is left at its end, and {@link #rows} then fails naming it.
     *
     * <pre>{@code
     * grid.scrollToRow("Header 1", "Value A").rows(Map.of("Header 1", "Value A"));
     * }</pre>
     */
    public AgGrid scrollToRow(String header, String value) {
        String cells = columnCells(header);
        if (!matchingCells(cells, value).isEmpty()) return this;
        Locator viewport = root.locator(selector("rowsViewport")).first();
        if (viewport.count() == 0) return this;
        viewport.evaluate("v => { v.scrollTop = 0; }");
        page.waitForTimeout(ROWS_DRAWN_MS);
        while (matchingCells(cells, value).isEmpty()) {
            if (!(Boolean) viewport.evaluate(SCROLL_DOWN)) return this;
            page.waitForTimeout(ROWS_DRAWN_MS);
        }
        return this;
    }

    /** How long the grid gets to draw its rows after each scroll. */
    private static final int ROWS_DRAWN_MS = 150;

    /** JavaScript (viewport): scrolls down by most of its height; false if it was at the end already. */
    private static final String SCROLL_DOWN = """
            v => {
              const before = v.scrollTop;
              v.scrollTop = before + Math.max(v.clientHeight * 0.8, 1);
              return v.scrollTop > before;
            }""";

    /** Every row (all its parts, pinned or not) whose columns show all the given values; fails if none. */
    public Locator rows(Map<String, String> match) {
        if (match.isEmpty()) {
            throw new IllegalArgumentException("Give at least one column and value to find grid rows");
        }
        Set<String> rowIndexes = null;
        for (Map.Entry<String, String> column : match.entrySet()) {
            String cells = columnCells(column.getKey());
            if (!waitForMatch(cells, column.getValue())) {
                Assert.fail("'" + column.getValue() + "' was not shown in the grid column '" + column.getKey()
                        + "' within " + Config.getAssertionMs() + " ms, on " + page.url());
            }
            List<String> found = matchingCells(cells, column.getValue()).stream().map(place -> place.get(0)).toList();
            if (rowIndexes == null) {
                rowIndexes = new LinkedHashSet<>(found);
            } else {
                rowIndexes.retainAll(found);
            }
        }
        if (rowIndexes.isEmpty()) {
            Assert.fail("No grid row where " + describe(match) + ", on " + page.url());
        }
        StringJoiner anyOfThem = new StringJoiner(", ");
        rowIndexes.forEach(index -> anyOfThem.add(selector("row") + "[row-index='" + index + "']"));
        return root.locator(anyOfThem.toString());
    }

    /** The {@code targetHeader} cells of every matching row: {@code grid.cells(Map.of("Name", "COE"), "Email")}. */
    public Locator cells(Map<String, String> match, String targetHeader) {
        return cellIn(rows(match), targetHeader);
    }

    /** The cell of a column in a row you have (searching its pinned and scrolling parts). */
    public Locator cellIn(Locator row, String targetHeader) {
        return row.locator(selector("cell") + "[col-id='" + columnId(targetHeader) + "']");
    }

    /** What the {@code targetHeader} cells of the matching rows show, top to bottom: text or field value, trimmed. */
    public List<String> values(Map<String, String> match, String targetHeader) {
        return shownValues(cells(match, targetHeader));
    }

    /**
     * ONE CELL: checks that, in every row matching {@code match}, the {@code targetHeader} column shows
     * {@code expected}. Spaces are ignored and numbers compared by value (70 is 70.00). Fails if no row matches, or
     * if the rows show no {@code targetHeader} cell (for example a column scrolled out of view).
     * Use it to check one column; to check several columns of a row, use {@link #verifyRow}.
     *
     * <pre>{@code
     * // the row whose Header 1 is Item A must show 100 in Header 2
     * grid.verifyValue(Map.of("Header 1", "Item A"), "Header 2", "100");
     *
     * // match on two columns: every row whose Header 1 is Item A and Header 3 is 20 must show 100 in Header 2
     * grid.verifyValue(Map.of("Header 1", "Item A", "Header 3", "20"), "Header 2", "100");
     * }</pre>
     */
    public AgGrid verifyValue(Map<String, String> match, String targetHeader, String expected) {
        List<String> values = values(match, targetHeader);
        if (values.isEmpty()) {
            throw new AssertionError("The rows of " + name() + " matching " + match + " show no '" + targetHeader
                    + "' cell");
        }
        for (String actual : values) {
            if (!sameValue(actual, expected)) {
                throw new AssertionError("'" + targetHeader + "' in the rows of " + name() + " matching " + match
                        + " shows '" + actual + "', expected '" + expected + "'");
            }
        }
        return this;
    }

    /**
     * ONE ROW, SEVERAL CELLS: the first entry of {@code row} finds the row, and every other entry is a column it must
     * show, each checked by {@link #verifyValue}. Stops at the first difference. Keep the map in column order (a
     * LinkedHashMap, or a Cucumber table row), so the first entry is the one that finds the row. If the first entry
     * has no column name (null or blank), this is {@link #verifyRowWhoseKeyColumnHasNoHeader}.
     *
     * <pre>{@code
     * // the row whose Header 1 is Item A must show 100 in Header 2 and 20 in Header 3
     * Map<String, String> row = new LinkedHashMap<>();
     * row.put("Header 1", "Item A");   // finds the row
     * row.put("Header 2", "100");      // checked
     * row.put("Header 3", "20");       // checked
     * grid.verifyRow(row);
     * // the same as
     * grid.verifyValue(Map.of("Header 1", "Item A"), "Header 2", "100")
     *     .verifyValue(Map.of("Header 1", "Item A"), "Header 3", "20");
     * }</pre>
     */
    public AgGrid verifyRow(Map<String, String> row) {
        Map.Entry<String, String> key = row.entrySet().iterator().next();
        if (key.getKey() == null || key.getKey().isBlank()) return verifyRowWhoseKeyColumnHasNoHeader(row);
        // an empty table cell (null) is "": the row whose key column is empty
        Map<String, String> match = Map.of(key.getKey(), key.getValue() == null ? "" : key.getValue());
        row.forEach((header, expected) -> {
            if (!key.getKey().equals(header)) verifyValue(match, header, expected);
        });
        return this;
    }

    /**
     * ONE ROW, WHEN THE COLUMN THAT NAMES THE ROW HAS NO HEADER TEXT. {@link #verifyRow} finds a row by a column's
     * header, so it cannot use a column whose header is empty (columns are found by their header text). Here the
     * first entry has no column name (null or blank: a Cucumber table whose top-left cell is empty), so the row is
     * found the other way round: the row showing every other value is found, and it must show the first value
     * somewhere. {@link #verifyRow} calls this for such a row, so steps need not choose.
     * <p>
     * The other values should pick out one row: if two rows show them all, one showing the first value is enough.
     * When it fails, the message says which row was not found, or that the first value is not in it.
     *
     * <pre>{@code
     * // the Item column has no header: the row whose Header 1 is 100 and Header 2 is 20 must show Item A
     * Map<String, String> row = new LinkedHashMap<>();
     * row.put(null, "Item A");      // no column name: shown somewhere in the row
     * row.put("Header 1", "100");   // finds the row
     * row.put("Header 2", "20");    // finds the row
     * grid.verifyRowWhoseKeyColumnHasNoHeader(row);
     *
     * // as a Cucumber table, for "Verify grid displays row details"
     * |        | Header 1 | Header 2 |
     * | Item A | 100      | 20       |
     * }</pre>
     *
     * @throws AssertionError if no row shows the other values, or that row does not show the first value
     */
    public AgGrid verifyRowWhoseKeyColumnHasNoHeader(Map<String, String> row) {
        Iterator<Map.Entry<String, String>> entries = row.entrySet().iterator();
        String key = entries.next().getValue();
        Map<String, String> values = new LinkedHashMap<>();
        entries.forEachRemaining(cell -> values.put(cell.getKey(), cell.getValue() == null ? "" : cell.getValue()));
        Locator found = rows(values);   // fails if no row shows all of them
        if (key == null || key.isBlank()) return this;   // no name to look for: the row showing the values is enough
        UiAssertions.assertVisible(found.getByText(key, new Locator.GetByTextOptions().setExact(true)).first(),
                "'" + key + "' in the row of " + name() + " where " + values);
        return this;
    }

    /**
     * Elements of a type (checkbox, radio, button, link, input, dropdown, image, or any CSS selector) anywhere in
     * the matching rows: {@code grid.elements(match, "checkbox")}.
     */
    public Locator elements(Map<String, String> match, String elementType) {
        return rows(match).locator(elementSelector(elementType));
    }

    /** Like {@link #elements(Map, String)}, inside one column: {@code grid.elements(match, "link", "Header 3")}. */
    public Locator elements(Map<String, String> match, String elementType, String targetHeader) {
        return cells(match, targetHeader).locator(elementSelector(elementType));
    }

    /** What a column shows, top to bottom in row-index order (AG Grid sorts on screen, not in the page). */
    @SuppressWarnings("unchecked")
    public List<String> columnValues(String header) {
        return ((List<String>) root.locator(columnCells(header)).evaluateAll(CELL_VALUES_IN_ROW_ORDER))
                .stream().map(String::trim).toList();
    }

    /** A number as grids show it: optional sign, digits (thousands may be grouped with commas), optional decimals. */
    private static final Pattern NUMBER = Pattern.compile("[+-]?(\\d{1,3}(,\\d{3})+|\\d+)?(\\.\\d+)?");

    /**
     * True if a cell value equals the expected one, whitespace collapsed and numbers by value ("70" = "70.00"). An
     * empty expected value (null or blank: an empty Cucumber table cell) matches only an empty cell: '', spaces, or
     * {@link #EMPTY_CELL} ("-", how the grid shows no value); a cell showing anything else does not match.
     */
    public static boolean sameValue(String actual, String expected) {
        String a = normalized(actual);
        String e = normalized(expected);
        if (a.equals(e)) return true;
        BigDecimal aNumber = number(a);
        BigDecimal eNumber = number(e);
        return aNumber != null && eNumber != null && aNumber.compareTo(eNumber) == 0;
    }

    /** What the grid shows in a cell with no value; compared as "" (empty). */
    public static final String EMPTY_CELL = "-";

    /**
     * A value as compared: null as "", runs of spaces as one, trimmed, and {@link #EMPTY_CELL} as "". Keep in step with
     * {@code norm} in {@link #MATCHING_CELLS}, which does the same in the browser.
     */
    private static String normalized(String value) {
        String text = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return text.equals(EMPTY_CELL) ? "" : text;
    }

    /** The number a text shows, or null if it is not a number. */
    private static BigDecimal number(String text) {
        if (!NUMBER.matcher(text).matches() || !text.matches(".*\\d.*")) return null;
        return new BigDecimal(text.replace(",", ""));
    }

    /**
     * JavaScript helpers: {@code text(cell)} (what innerText shows), {@code fields(cell)} (its text inputs, textareas
     * and dropdowns) and {@code shown(field)} (a dropdown's selected text).
     */
    private static final String FIELDS = """
            const text = c => c.innerText ?? c.textContent ?? '';
            const shown = el => el.tagName === 'SELECT'
                ? [...el.selectedOptions].map(o => o.textContent).join(' ')
                : el.value;
            const fields = c => [...c.querySelectorAll(
                "input:not([type=checkbox]):not([type=radio]):not([type=hidden]), textarea, select")];
            """;

    /** JavaScript (cells): what each cell shows, its field values joined by a space, else its text. */
    private static final String CELL_VALUES = "cells => {" + FIELDS + """
              return cells.map(c => {
                const fs = fields(c);
                return fs.length ? fs.map(shown).join(' ') : text(c);
              });
            }""";

    /** As {@link #CELL_VALUES}, ordered by row-index when every row has one. */
    private static final String CELL_VALUES_IN_ROW_ORDER = "cells => {" + FIELDS + """
              const value = c => { const fs = fields(c); return fs.length ? fs.map(shown).join(' ') : text(c); };
              const scanned = cells.map(c => ({ index: Number(c.closest('[row-index]')?.getAttribute('row-index')),
                                                 value: value(c) }));
              if (scanned.every(s => !Number.isNaN(s.index))) scanned.sort((a, b) => a.index - b.index);
              return scanned.map(s => s.value);
            }""";

    /** What each cell of a locator shows, trimmed, in page order: its fields' values, or its text. */
    @SuppressWarnings("unchecked")
    private static List<String> shownValues(Locator cells) {
        return ((List<String>) cells.evaluateAll(CELL_VALUES)).stream().map(String::trim).toList();
    }

    /**
     * JavaScript (cells, want): [row-index, col-id] of each cell whose text or field value is {@code want}, as sameValue.
     */
    private static final String MATCHING_CELLS = "(cells, want) => {" + FIELDS + """
              const norm = s => { const t = (s ?? '').replace(/\\s+/g, ' ').trim(); return t === '-' ? '' : t; };   // '-' = EMPTY_CELL
              const NUMBER = /^[+-]?(\\d{1,3}(,\\d{3})+|\\d+)?(\\.\\d+)?$/;
              const number = s => NUMBER.test(s) && /\\d/.test(s) ? Number(s.replace(/,/g, '')) : null;
              const target = norm(want);
              const targetNumber = number(target);
              const same = s => {
                const text = norm(s);
                return text === target || (targetNumber !== null && number(text) === targetNumber);
              };
              return cells
                  .filter(c => same(text(c)) || fields(c).some(f => same(shown(f))))
                  .map(c => [c.closest('[row-index]').getAttribute('row-index'), c.getAttribute('col-id')]);
            }""";

    /** The CSS selector of a column's cells in every row. */
    private String columnCells(String header) {
        return selector("row") + " " + selector("cell") + "[col-id='" + columnId(header) + "']";
    }

    /** The [row-index, col-id] of each cell matching {@code cellSelector} that shows the value, right now. */
    @SuppressWarnings("unchecked")
    private List<List<String>> matchingCells(String cellSelector, String value) {
        return (List<List<String>>) root.locator(cellSelector).evaluateAll(MATCHING_CELLS, value);
    }

    /** Waits up to ui.waits.assertionMs for a cell matching {@code cellSelector} to show the value (every 100 ms). */
    private boolean waitForMatch(String cellSelector, String value) {
        long end = System.currentTimeMillis() + Config.getAssertionMs();
        while (true) {
            if (!matchingCells(cellSelector, value).isEmpty()) return true;
            if (System.currentTimeMillis() >= end) return false;
            page.waitForTimeout(100);
        }
    }

    /** A locator for the cells at the given [row-index, col-id] places; it matches nothing if there are none. */
    private Locator cellsAt(List<List<String>> places) {
        if (places.isEmpty()) {
            return root.locator(selector("cell") + ":not(*)");
        }
        StringJoiner anyOfThem = new StringJoiner(", ");
        places.forEach(place -> anyOfThem.add(selector("row") + "[row-index='" + place.get(0) + "'] "
                + selector("cell") + "[col-id='" + place.get(1) + "']"));
        return root.locator(anyOfThem.toString());
    }

    /** The selector for an element type: its ag-grid.json entry (case ignored), else the text as a CSS selector. */
    private static String elementSelector(String elementType) {
        String name = elementType.trim().toLowerCase(Locale.ROOT);
        return ELEMENT_TYPES.contains(name) ? selector(name) : elementType.trim();
    }

    /** The ag-grid.json entries that are element types; the others (row, cell, ...) are the grid's structure. */
    private static final Set<String> ELEMENT_TYPES =
            Set.of("checkbox", "radio", "button", "link", "input", "dropdown", "image");

    /** "'Header 1' is 'Value A' and 'Header 2' is 'Value Z'", for messages. */
    private static String describe(Map<String, String> match) {
        StringJoiner text = new StringJoiner(" and ");
        match.forEach((header, value) -> text.add("'" + header + "' is '" + value + "'"));
        return text.toString();
    }

    /** The selector of a grid locator, for building row and cell lookups. */
    private static String selector(String name) {
        return LocatorRepository.get(LOCATORS, name).selector();
    }
}
