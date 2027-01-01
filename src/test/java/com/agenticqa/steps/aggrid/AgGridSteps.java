package com.agenticqa.steps.aggrid;

import com.agenticqa.core.TestSession;
import com.agenticqa.library.ui.aggrid.AgGrid;
import com.agenticqa.library.ui.aggrid.SortOrder;
import com.agenticqa.library.ui.aggrid.SortOrder.DateOrder;
import com.agenticqa.library.ui.aggrid.SortOrder.Kind;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.Locator;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * Grid steps on the current window's grid, columns by header text and rows by a header | value table; see
 * docs/grid-checks.md and docs/multiple-grids.md. On a window with several grids, pick one first ("I use the grid ...").
 */
public class AgGridSteps {

    private static final String CHECKBOX = "checkbox";

    private final WindowNavigator windows;
    private final TestSession session;

    /** Pico injects the window navigator and the session (which keeps the grid picked per window). */
    public AgGridSteps(WindowNavigator windows, TestSession session) {
        this.windows = windows;
        this.session = session;
    }

    /**
     * Picks the current window's grid with this column; later grid steps on this window use it, other windows keep
     * their own. Waits for it, so a wrong or shared column fails here.
     */
    @When("I use the grid with column {string}")
    public void useGridWithColumn(String column) {
        session.useGrid(windows.current().window(), column);
        agGrid().waitUntilLoaded();
    }

    /**
     * Picks the current window's grid inside a locator of its page object (for grids with the same columns), like
     * "I use the grid with column ..."; waits for it.
     */
    @When("I use the grid in {string}")
    public void useGridIn(String containerName) {
        windows.current().agGridIn(containerName).waitUntilLoaded();   // fails before the choice is kept
        session.useGridIn(windows.current().window(), containerName);
    }

    /** Goes back to the current window's only grid: {@code When I use the only grid}. */
    @When("I use the only grid")
    public void useOnlyGrid() {
        session.useGrid(windows.current().window(), null);
    }

    /** The grid of the current window. */
    private AgGrid agGrid() {
        return windows.current().agGrid();
    }

    /** Waits until the grid has loaded: {@code Then Verify grid is loaded}. */
    @Then("Verify grid is loaded")
    public void gridIsLoaded() {
        agGrid().waitUntilLoaded();
    }

    /** Checks a column shows a value, waiting for it. */
    @Then("Verify grid column {string} contains {string}")
    public void columnContains(String header, String value) {
        assertTrue(agGrid().contains(header, value), "grid column '" + header + "' shows '" + value + "'");
    }

    /** Checks a column does not show a value, once the grid has loaded. */
    @Then("Verify grid column {string} does not contain {string}")
    public void columnDoesNotContain(String header, String value) {
        AgGrid grid = agGrid().waitUntilLoaded();
        assertEquals(grid.cell(header, value).count(), 0,
                "grid column '" + header + "' should not show '" + value + "', but does");
    }

    /** Checks a column shows each value of a one-column table, in any order. */
    @Then("Verify grid column {string} shows")
    public void columnShows(String header, List<String> values) {
        AgGrid grid = agGrid().waitUntilLoaded();
        for (String value : values) {
            assertTrue(grid.contains(header, value), "grid column '" + header + "' shows '" + value + "'");
        }
    }

    /**
     * One column, in the rows matching the table: calls {@link AgGrid#verifyValue}. Spaces are ignored and numbers
     * compared by value (70 is 70.00). The table is column header | value; with several lines a row must match all.
     *
     * <pre>
     * Then Verify "Header 2" is "100" in grid rows matching
     *   | Header 1 | Item A |
     * </pre>
     * Every row whose Header 1 is Item A must show 100 in Header 2.
     */
    @Then("Verify {string} is {string} in grid rows matching")
    public void cellInMatchingRowIs(String targetHeader, String expected, Map<String, String> match) {
        agGrid().verifyValue(match, targetHeader, expected);
    }

    /**
     * Several rows, several columns: each table row is checked by {@link AgGrid#verifyRow}, where its first column
     * finds the grid row and every other column must show its value. Stops at the first difference.
     *
     * <pre>
     * Then Verify grid displays row details
     *   | Header 1 | Header 2 | Header 3 |
     *   | Item A   | 100      | 20       |
     *   | Item B   | 20       | 200      |
     * </pre>
     * The row whose Header 1 is Item A must show 100 in Header 2 and 20 in Header 3; the Item B row 20 and 200.
     * <p>
     * A grid column with no header text: leave the top-left cell empty. The row showing the other values is found,
     * and it must show the first value ({@link AgGrid#verifyRowWhoseKeyColumnHasNoHeader}):
     * <pre>
     *   |        | Header 1 | Header 2 |
     *   | Item A | 100      | 20       |
     * </pre>
     */
    @Then("Verify grid displays row details")
    public void rowsShow(List<Map<String, String>> rows) {
        AgGrid grid = agGrid();
        rows.forEach(grid::verifyRow);
    }

    /**
     * Like "Verify grid displays row details", for a table whose top-left cell is empty: {@code keyHeader} is the
     * grid column the first table column finds rows by. Each table row is checked by {@link AgGrid#verifyRow}.
     * Cucumber gives the blank cell as "" or null (by version), so both count as blank.
     *
     * <pre>
     * Then Verify grid displays row details identified by "Item"
     *   |        | Header 1 | Header 2 |
     *   | Item A | 100      | 20       |
     *   | Item B | 20       | 200      |
     * </pre>
     * The row whose Item is Item A must show 100 in Header 1 and 20 in Header 2; the Item B row 20 and 200.
     */
    @Then("Verify grid displays row details identified by {string}")
    public void rowsByShow(String keyHeader, List<Map<String, String>> rows) {
        AgGrid grid = agGrid();
        for (Map<String, String> line : rows) {
            Map<String, String> row = new LinkedHashMap<>();      // keeps the order: the key column first
            line.forEach((header, value) ->
                    row.put(header == null || header.isBlank() ? keyHeader : header,   // blank top-left cell -> keyHeader
                            value == null ? "" : value));         // empty cell = expect an empty cell
            grid.verifyRow(row);
        }
    }

    /** Ticks the checkbox of the matching rows, wherever it is in the row. */
    @When("I check the grid rows matching")
    public void checkMatchingRow(Map<String, String> match) {
        agGrid().elements(match, CHECKBOX).all().forEach(Locator::check);
    }

    /** Unticks the checkbox of the matching rows. */
    @When("I uncheck the grid rows matching")
    public void uncheckMatchingRow(Map<String, String> match) {
        List<Locator> checkboxes = agGrid().elements(match, CHECKBOX).all();
        assertFalse(checkboxes.isEmpty(), "a checkbox in the grid rows matching " + match);
        for (Locator checkbox : checkboxes) {
            checkbox.uncheck();
            assertFalse(checkbox.isChecked(), "checkbox in the grid rows matching " + match + " is unchecked");
        }
    }

    /** Ticks the checkbox in a given column of the matching rows. */
    @When("I check {string} in the grid rows matching")
    public void checkInMatchingRow(String checkboxHeader, Map<String, String> match) {
        agGrid().elements(match, CHECKBOX, checkboxHeader).all().forEach(Locator::check);
    }

    /** Checks the checkbox of the matching rows is ticked. */
    @Then("Verify grid rows matching are checked")
    public void matchingRowIsChecked(Map<String, String> match) {
        for (Locator checkbox : agGrid().elements(match, CHECKBOX).all()) {
            assertTrue(checkbox.isChecked(), "every checkbox in the grid rows matching " + match + " is checked");
        }
    }

    /** Checks the checkbox of the matching rows is not ticked. */
    @Then("Verify grid rows matching are not checked")
    public void matchingRowIsNotChecked(Map<String, String> match) {
        for (Locator checkbox : agGrid().elements(match, CHECKBOX).all()) {
            assertFalse(checkbox.isChecked(), "no checkbox in the grid rows matching " + match + " is checked");
        }
    }

    /** Clicks a cell in the first matching row. */
    @When("I click {string} in the grid rows matching")
    public void clickCellInMatchingRow(String targetHeader, Map<String, String> match) {
        agGrid().cells(match, targetHeader).first().click();
    }

    /** Clicks an element of a type (checkbox, button, link ... or CSS) in the first matching row. */
    @When("I click the {string} in the grid rows matching")
    public void clickElementInMatchingRow(String elementType, Map<String, String> match) {
        agGrid().elements(match, elementType).first().click();
    }

    /** Clicks an element of a type in a given column of the first matching row. */
    @When("I click the {string} in column {string} of the grid rows matching")
    public void clickElementInColumnOfMatchingRow(String elementType, String targetHeader, Map<String, String> match) {
        agGrid().elements(match, elementType, targetHeader).first().click();
    }

    // ------------------------------------------------------------------------------------- columns (AgGridColumns)

    /** Checks every column of the table is shown; fails once, naming all missing ones. */
    @Then("Verify grid columns are shown")
    public void columnsShown(List<String> headers) {
        agGrid().waitUntilLoaded().columns().verifyVisible(headers);
    }

    /** Resizes a column by that many pixels (negative narrows) and checks it is then wider (or narrower). */
    @When("I resize the grid column {string} by {int} pixels")
    public void resizeColumn(String header, int by) {
        agGrid().waitUntilLoaded().columns().resize(header, by, null, null);
    }

    /**
     * Resizes several columns, each by the pixels under its header (negative narrows), and checks each is then wider
     * (or narrower) than it was, by any amount: a maxWidth may stop it short. Resizes all, then fails once, naming
     * every column that went wrong.
     *
     * @example
     * For the table
     *   | Header1 | Header2 |
     *   | 100     | -20     |
     * Header1 is made wider and Header2 narrower.
     */
    @When("I resize the grid columns by pixels")
    public void resizeColumns(List<List<String>> table) {
        agGrid().waitUntilLoaded().columns().resize(headersWithPixels(table));
    }

    /** Resizes a column with a maxWidth: the width must be before + by, never more than the maximum. */
    @When("I resize the grid column {string} by {int} pixels, up to {int} pixels wide")
    public void resizeColumnUpTo(String header, int by, int maxWidth) {
        agGrid().waitUntilLoaded().columns().resize(header, by, null, (double) maxWidth);
    }

    /** Drags the column past its maximum and checks it stops there. */
    @Then("Verify grid column {string} cannot be wider than {int} pixels")
    public void cannotBeWider(String header, int maxWidth) {
        agGrid().waitUntilLoaded().columns().verifyMaxWidth(header, maxWidth);
    }

    /** Drags the column past its minimum and checks it stops there. */
    @Then("Verify grid column {string} cannot be narrower than {int} pixels")
    public void cannotBeNarrower(String header, int minWidth) {
        agGrid().waitUntilLoaded().columns().verifyMinWidth(header, minWidth);
    }

    /** Opens a column's filter: in the Filters side panel if the grid has one, else by the button in its header. */
    @When("I click the filter button of grid column {string}")
    public void clickFilterButton(String header) {
        agGrid().waitUntilLoaded().filters().button(header).click();
    }

    /**
     * Filters each column (headers in row 1) by the value under it and checks it; fails once, naming every failure.
     */
    @Then("Verify grid header filter feature")
    public void verifyFilters(List<List<String>> table) {
        List<String> headers = table.get(0);
        List<String> values = table.size() > 1 ? table.get(1) : List.of();
        Map<String, String> columns = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            String value = i < values.size() && values.get(i) != null ? values.get(i).trim() : "";
            if (value.isEmpty()) missing.add(headers.get(i));
            columns.put(headers.get(i), value);
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Give a value to filter by under each header, in a second row; none under: "
                    + String.join(", ", missing));
        }
        agGrid().waitUntilLoaded().filters().verify(columns);
    }

    /**
     * Sorts each column both ways and checks it; fails once at the end. An optional second row gives the kinds
     * (number, date, time, text, natural, auto; "date MDY" for month first).
     */
    @Then("Verify grid headers sorting functionality")
    public void verifySorting(List<List<String>> table) {
        List<String> headers = table.get(0);
        List<String> kinds = table.size() > 1 ? table.get(1) : List.of();
        Map<String, Kind> columns = new LinkedHashMap<>();
        DateOrder order = null;
        for (int i = 0; i < headers.size(); i++) {
            String[] parts = (i < kinds.size() && kinds.get(i) != null ? kinds.get(i).trim() : "").split("\\s+");
            columns.put(headers.get(i), SortOrder.kind(parts[0]));
            if (parts.length > 1) order = parts[1].equalsIgnoreCase("MDY") ? DateOrder.MDY : DateOrder.DMY;
        }
        agGrid().waitUntilLoaded().sorting().verify(columns, order);
    }

    /**
     * Returns each header of a resize table with the whole number of pixels under it; fails naming every header
     * without one.
     *
     * @example
     * For the table
     *   | Header1 | Header2 |
     *   | 100     | -20     |
     * headersWithPixels(table) returns {Header1=100, Header2=-20}
     */
    private static Map<String, Integer> headersWithPixels(List<List<String>> table) {
        List<String> headers = table.get(0);
        List<String> values = table.size() > 1 ? table.get(1) : List.of();
        Map<String, Integer> columns = new LinkedHashMap<>();
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            String value = i < values.size() && values.get(i) != null ? values.get(i).trim() : "";
            if (!value.matches("[+-]?\\d+")) {
                wrong.add(headers.get(i));
                continue;
            }
            columns.put(headers.get(i).trim(), Integer.parseInt(value));
        }
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException("Give a whole number of pixels under each header, in a second row"
                    + " (100 widens, -20 narrows); none under: " + String.join(", ", wrong));
        }
        return columns;
    }

}
