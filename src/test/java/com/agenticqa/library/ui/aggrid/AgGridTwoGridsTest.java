package com.agenticqa.library.ui.aggrid;

import com.agenticqa.pages.femodule.PricePage;
import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * AgGrid on a page with two visible grids (AG Grid markup, both with a row-index 0): each grid is found by a
 * column only it has, and its lookups never reach into the other grid. No application needed.
 */
public class AgGridTwoGridsTest {

    private static final String PAGE = """
            <html><body>
              %s
              %s
            </body></html>""".formatted(
            agGrid("Booking", List.of("Booking A", "Booking B"), "Status", List.of("Open", "Closed")),
            agGrid("Customer", List.of("Ada", "Booking A"), "Status", List.of("Closed", "Open")));

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private Healer healer;

    @BeforeClass
    public void openPage() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
        page = browser.newPage();
        page.setContent(PAGE);
        healer = new Healer();
    }

    @AfterClass(alwaysRun = true)
    public void close() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @Test
    public void gridWithoutColumnFailsClearlyWhenThePageHasTwo() {
        AssertionError error = expectThrows(AssertionError.class, () -> new AgGrid(page, healer).waitUntilLoaded());
        assertTrue(error.getMessage().contains("2 grids on"), error.getMessage());
    }

    @Test
    public void eachGridIsFoundByItsOwnColumn() {
        AgGrid bookings = new AgGrid(page, healer, "Booking").waitUntilLoaded();
        AgGrid customers = new AgGrid(page, healer, "Customer").waitUntilLoaded();

        assertEquals(bookings.columnValues("Status"), List.of("Open", "Closed"));
        assertEquals(customers.columnValues("Status"), List.of("Closed", "Open"));
        assertEquals(bookings.values(Map.of("Booking", "Booking A"), "Status"), List.of("Open"));
        assertEquals(customers.values(Map.of("Customer", "Ada"), "Status"), List.of("Closed"));
    }

    @Test
    public void verifyValueAndVerifyRowCheckTheMatchingRowsOfThatGridOnly() {
        AgGrid bookings = new AgGrid(page, healer, "Booking").waitUntilLoaded();
        Map<String, String> row = new LinkedHashMap<>();
        row.put("Booking", "Booking B");   // finds the row
        row.put("Status", "Closed");       // checked
        bookings.verifyValue(Map.of("Booking", "Booking A"), "Status", " Open ")   // spaces ignored
                .verifyRow(row);

        AssertionError wrong = expectThrows(AssertionError.class,
                () -> bookings.verifyValue(Map.of("Booking", "Booking A"), "Status", "Closed"));
        assertTrue(wrong.getMessage().startsWith("'Status' in the rows of ") && wrong.getMessage()
                .endsWith(" matching {Booking=Booking A} shows 'Open', expected 'Closed'"), wrong.getMessage());
        // each grid checks its own rows
        new AgGrid(page, healer, "Customer").waitUntilLoaded()
                .verifyValue(Map.of("Customer", "Ada"), "Status", "Closed");
    }

    @Test
    public void aTableRowWithAnEmptyTopLeftCellIsFoundByItsOtherValues() {
        AgGrid bookings = new AgGrid(page, healer, "Booking").waitUntilLoaded();
        Map<String, String> line = new LinkedHashMap<>();
        line.put(null, "Booking B");   // how Cucumber gives the empty top-left cell
        line.put("Status", "Closed");
        bookings.verifyRow(line);   // no column name: verifyRowWhoseKeyColumnHasNoHeader; the Closed row shows Booking B

        line.put(null, "Booking A");   // the Closed row does not show Booking A
        AssertionError wrong = expectThrows(AssertionError.class, () -> bookings.verifyRowWhoseKeyColumnHasNoHeader(line));
        assertTrue(wrong.getMessage().contains("'Booking A' in the row of "), wrong.getMessage());
        assertTrue(wrong.getMessage().contains(" where {Status=Closed}"), wrong.getMessage());
    }

    @Test
    public void emptyCellsInTheTableMatchEmptyGridCells() {
        Page items = browser.newPage();
        try {   // no header text for Item; Item B has two rows, each with an empty cell: "-" (how the grid shows it) or ''
            items.setContent("""
                    <div class="ag-root-wrapper">
                      <div class="ag-header">
                        <div class="ag-header-cell" col-id="item"><span class="ag-header-cell-text"></span></div>
                        <div class="ag-header-cell" col-id="h1"><span class="ag-header-cell-text">Header 1</span></div>
                        <div class="ag-header-cell" col-id="h2"><span class="ag-header-cell-text">Header 2</span></div>
                      </div>
                      <div class="ag-center-cols-container">
                        <div class="ag-row" row-index="0"><div class="ag-cell" col-id="item">Item A</div>
                          <div class="ag-cell" col-id="h1">100</div><div class="ag-cell" col-id="h2">20</div></div>
                        <div class="ag-row" row-index="1"><div class="ag-cell" col-id="item">Item B</div>
                          <div class="ag-cell" col-id="h1">20</div><div class="ag-cell" col-id="h2">-</div></div>
                        <div class="ag-row" row-index="2"><div class="ag-cell" col-id="item">Item B</div>
                          <div class="ag-cell" col-id="h1"></div><div class="ag-cell" col-id="h2">200</div></div>
                      </div>
                    </div>""");
            AgGrid grid = new AgGrid(items, healer).waitUntilLoaded();
            // |        | Header 1 | Header 2 |   as Cucumber gives it: the empty cells are null
            // | Item A | 100      | 20       |
            // | Item B | 20       |          |
            // | Item B |          | 200      |
            grid.verifyRow(line("Item A", "100", "20"));
            grid.verifyRow(line("Item B", "20", null));
            grid.verifyRow(line("Item B", null, "200"));

            AssertionError wrong = expectThrows(AssertionError.class, () -> grid.verifyRow(line("Item A", "20", null)));
            assertTrue(wrong.getMessage().contains("'Item A' in the row of "), wrong.getMessage());
            // a blank table cell means the grid cell must be empty: Item A's Header 2 shows 20, so this fails
            expectThrows(AssertionError.class, () -> grid.verifyRow(line("Item A", "100", null)));
            // a value in the table means the grid cell cannot be empty: Item B's Header 2 shows "-"
            expectThrows(AssertionError.class, () -> grid.verifyRow(line("Item B", "20", "5")));

            // a named first column with an empty cell: the row whose Header 1 is empty ("") must show 200 in Header 2
            Map<String, String> emptyKey = new LinkedHashMap<>();
            emptyKey.put("Header 1", null);
            emptyKey.put("Header 2", "200");
            grid.verifyRow(emptyKey);
            // no header and no name: the row showing Header 1 = 20 is enough
            grid.verifyRow(line(null, "20", null));
        } finally {
            items.close();
        }
    }

    /** A table line with an empty top-left cell: Item, Header 1, Header 2 (null for an empty cell). */
    private static Map<String, String> line(String item, String header1, String header2) {
        Map<String, String> line = new LinkedHashMap<>();
        line.put(null, item);
        line.put("Header 1", header1);
        line.put("Header 2", header2);
        return line;
    }

    @Test
    public void verifyValueFailsWhenTheColumnHasNoCellDrawn() {
        Page scrolled = browser.newPage();
        try {   // the Hidden column is out of view: AG Grid has drawn its header, but no cells
            scrolled.setContent("""
                    <div class="ag-root-wrapper">
                      <div class="ag-header">
                        <div class="ag-header-cell" col-id="c1"><span class="ag-header-cell-text">Name</span></div>
                        <div class="ag-header-cell" col-id="c9"><span class="ag-header-cell-text">Hidden</span></div>
                      </div>
                      <div class="ag-center-cols-container">
                        <div class="ag-row" row-index="0"><div class="ag-cell" col-id="c1">Item A</div></div>
                      </div>
                    </div>""");
            AgGrid grid = new AgGrid(scrolled, healer).waitUntilLoaded();
            AssertionError noCell = expectThrows(AssertionError.class,
                    () -> grid.verifyValue(Map.of("Name", "Item A"), "Hidden", "100"));
            assertTrue(noCell.getMessage().endsWith(" matching {Name=Item A} show no 'Hidden' cell"),
                    noCell.getMessage());
        } finally {
            scrolled.close();
        }
    }

    @Test
    public void rowsOfOneGridNeverIncludeTheOtherGridsRowWithTheSameIndex() {
        AgGrid bookings = new AgGrid(page, healer, "Booking").waitUntilLoaded();
        // row-index 0 exists in both grids; only the Booking grid's row may come back
        assertEquals(bookings.rows(Map.of("Booking", "Booking A")).count(), 1);
        assertEquals(bookings.cellWithValue("Booking A").count(), 1);
        assertEquals(bookings.elements(Map.of("Status", "Open"), "checkbox").count(), 1);
    }

    @Test
    public void rootIsThatGridOnly() {
        Locator bookings = new AgGrid(page, healer, "Booking").waitUntilLoaded().root();
        assertEquals(bookings.count(), 1);
        assertEquals(bookings.locator(".ag-row").count(), 2);                     // its own 2 rows, not all 4
        assertEquals(bookings.locator(".ag-cell:text-is('Ada')").count(), 0);      // Ada is in the other grid
        assertEquals(new AgGrid(page, healer, "Customer").root().locator(".ag-cell:text-is('Ada')").count(), 1);
    }

    @Test
    public void gridChosenForTheWindowIsWhatPageObjectsUse() {
        TestSession session = new TestSession();
        session.bindToCurrentThread();
        try {
            PricePage price = new PricePage(page, healer);
            session.useGrid(page, "Customer");     // the step "I use the grid with column "Customer""
            assertEquals(price.agGrid().waitUntilLoaded().columnValues("Status"), List.of("Closed", "Open"));
            session.useGrid(page, "Booking");
            assertEquals(price.agGrid().waitUntilLoaded().columnValues("Status"), List.of("Open", "Closed"));
            session.useGrid(page, null);           // "I use the only grid": two grids, so it fails clearly
            expectThrows(AssertionError.class, () -> price.agGrid().waitUntilLoaded());
        } finally {
            session.close(false);                  // no browser was started: only unbinds
        }
        // outside a scenario no grid is chosen
        assertEquals(TestSession.chosenGridColumn(page), null);
    }

    @Test
    public void columnBothGridsHaveFailsClearly() {
        AssertionError error = expectThrows(AssertionError.class,
                () -> new AgGrid(page, healer, "Status").waitUntilLoaded());
        assertTrue(error.getMessage().contains("2 grids have a 'Status' column"), error.getMessage());
    }

    /** A minimal AG Grid: header cells and cells with col-id, rows with row-index, a checkbox per row. */
    private static String agGrid(String firstHeader, List<String> first, String secondHeader, List<String> second) {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < first.size(); i++) {
            rows.append("""
                    <div class="ag-row" row-index="%d">
                      <div class="ag-cell" col-id="c1">%s</div>
                      <div class="ag-cell" col-id="c2">%s</div>
                      <div class="ag-cell" col-id="sel"><input type="checkbox"></div>
                    </div>""".formatted(i, first.get(i), second.get(i)));
        }
        return """
                <div class="ag-root-wrapper">
                  <div class="ag-header">
                    <div class="ag-header-cell" col-id="c1"><span class="ag-header-cell-text">%s</span></div>
                    <div class="ag-header-cell" col-id="c2"><span class="ag-header-cell-text">%s</span></div>
                  </div>
                  <div class="ag-center-cols-container">%s</div>
                </div>""".formatted(firstHeader, secondHeader, rows);
    }
}
