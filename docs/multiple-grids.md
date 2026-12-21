# Grids: one grid or several on a page

Every page object can give you its grid with `agGrid()`. All grids use the same class,
[AgGrid](../src/main/java/com/agenticqa/library/ui/aggrid/AgGrid.java), so no page needs grid code of its own.

## One grid

`agGrid()` comes from [PageComponent](../src/main/java/com/agenticqa/pages/PageComponent.java), which every page object
implements. It looks for the AG Grid element (`.ag-root-wrapper`) in that page's window, and searches only inside it.
Columns are found by their header text, rows by the values they show.

```java
AgGrid grid = pages.price().agGrid().waitUntilLoaded();   // the Price window's grid
AgGrid current = windows.current().agGrid();              // the grid of the window the scenario is on
```

```java
Map<String, String> match = Map.of("Header 1", "Value A");          // rows where Header 1 shows Value A

grid.values(match, "Header 2");                                     // what Header 2 shows in those rows
grid.cells(match, "Header 2").first().click();                      // click a cell
grid.elements(match, "checkbox").all().forEach(Locator::check);     // tick the checkbox of each row
```

Call `waitUntilLoaded()` first: it waits for the header and the rows, and fails clearly if there is no grid.
Every function is listed [below](#every-aggrid-function-in-one-line).

## Several grids

With two grids on a page, `agGrid()` cannot know which one you mean, and `waitUntilLoaded()` fails and says so. Name
the grid by a column only it has, or, when both have the same columns, by the element around it.

```java
// by a column only it has
AgGrid first = pages.price().agGrid("Header 1").waitUntilLoaded();

// by its container, the parent element around it
AgGrid second = pages.price().agGridIn("secondGridContainer").waitUntilLoaded();
```

`secondGridContainer` is the name of a locator field in the page object, here `PricePage`. It finds the parent element:

```html
<div id="second-grid">                      <!-- the container -->
  <div class="ag-root-wrapper">...</div>    <!-- the grid -->
</div>
```

```java
public final Locator secondGridContainer;

// in the constructor
this.secondGridContainer = this.plainPage.locator("#second-grid");   // must hold one grid only
```

From there everything works as with one grid, and never touches the other grid's rows.

## How `AgGrid` works

AG Grid draws every grid with the same HTML, and `AgGrid` relies only on that (shortened):

```html
<div class="ag-root-wrapper">                                   <!-- the grid -->
  <div class="ag-header-cell" col-id="h1">Header 1</div>        <!-- a column: its text and its id -->
  <div class="ag-header-cell" col-id="h2">Header 2</div>
  <div class="ag-row" row-index="0">                            <!-- a row -->
    <div class="ag-cell" col-id="h1">Value A</div>              <!-- a cell: same col-id as its header -->
    <div class="ag-cell" col-id="h2">100</div>
  </div>
</div>
```

This is what `grid.values(Map.of("Header 1", "Value A"), "Header 2")` does with it:

| Step | What happens | Result |
|---|---|---|
| 1. Grid | looks only inside this grid's `.ag-root-wrapper` | other grids are never touched |
| 2. Column | finds the header showing exactly "Header 1" and reads its `col-id` | `h1` |
| 3. Row | waits until a cell with `col-id="h1"` shows "Value A", and reads the `row-index` of its row | `0` |
| 4. Cell | in the row with that index, takes the cell with the `col-id` of "Header 2" | the cell `h2` |
| 5. Value | reads the cell's text, or the value of an input or dropdown in it | `100` |

`rows` does steps 1 to 3, `cells` adds step 4, `values` adds step 5, and `elements` looks for a checkbox, button or link
in the rows or cells found.

- **Moving a column breaks nothing:** columns are found by header text, never by position.
- **Several columns in `match`:** a row must show all of them.
- **Values are compared whole:** "COE" does not match "COE2". Extra spaces are ignored, `70` equals `70.00`, and `-` counts
  as empty.
- **Pinned columns:** AG Grid draws such a row in two or three parts with the same `row-index`. `rows` returns all the parts,
  so `rows(match).count()` can be more than the number of rows. Count `cells(match, "Header 1")` instead.
- **Only what is drawn is found:** AG Grid draws the rows and columns near the visible area. Scroll or filter first to reach
  others.
- **Rows are remembered by index:** after sorting or filtering, call `rows` or `cells` again.
- **Waiting:** up to `ui.waits.assertionMs` for the header and the value, then it fails naming what was missing.
- **The selectors** are in one file, [ag-grid.json](../src/main/resources/locators/ag-grid.json), and never heal: another
  row or cell would be the wrong one.

## Every `AgGrid` function in one line

```java
// the grid
grid.waitUntilLoaded();                          // waits for the header and rows; fails if no grid, or several
grid.root();                                     // the grid element, for anything not in this list
grid.name();                                     // the grid's name in error messages, like "the grid"
grid.page();                                     // the browser window the grid is in

// rows: match = Map.of("Header 1", "Value A"); give more columns to narrow it down
grid.rows(match);                                // the rows showing all those values; waits, fails if none
grid.scrollToRow("Header 1", "Value A");         // scrolls a long grid down until that row is drawn, then use rows
grid.cells(match, "Header 2");                   // the Header 2 cells of those rows
grid.cellIn(row, "Header 2");                    // the Header 2 cell of a row you already have
grid.values(match, "Header 2");                  // the texts of those cells, as a list
grid.elements(match, "button");                  // checkbox, radio, button, link, input, dropdown, image or CSS
grid.elements(match, "button", "Header 2");      // the same, only inside the Header 2 column

// columns
grid.contains("Header 1", "Value A");            // true if the column shows the value; waits for it
grid.columnValues("Header 1");                   // what the column shows, top to bottom
grid.cell("Header 1", "Value A");                // the column's cells with this value; does not wait
grid.cellWithValue("Value A");                   // cells with this value in any column; does not wait
grid.headerCell("Header 1");                     // the column's header cell
grid.columnId("Header 1");                       // AG Grid's own id of the column (col-id)

// checks
grid.verifyValue(match, "Header 2", "100");      // Header 2 shows 100 in every matching row (100 = 100.00)
grid.verifyRow(row1);                            // the first entry finds the row, the others are checked
grid.verifyRowWhoseKeyColumnHasNoHeader(row2);   // the same, when the first column has no header text
AgGrid.sameValue("70", "70.00");                 // true: spaces ignored, numbers compared by value

// used by the library itself
AgGrid.partSelector("filterPopup");              // a selector from ag-grid.json, or null if it is not there
```

`verifyRow` takes the columns in order, so use a `LinkedHashMap` or a Cucumber table row. Resizing,
filtering and sorting have their own doc: [grid-checks.md](grid-checks.md).

## In feature files

The grid steps ([AgGridSteps](../src/test/java/com/agenticqa/steps/aggrid/AgGridSteps.java)) work on the grid of the
window the scenario is on:

```gherkin
When I open the Price Booking window
Then Verify grid is loaded
And Verify grid column "Header 1" contains "Value A"
And Verify "Header 2" is "Value B" in grid rows matching
  | Header 1 | Value A |
When I check the grid rows matching
  | Header 1 | Value A |
```

With several grids, pick one first. The steps after it use that grid:

```gherkin
When I use the grid with column "Header 1"     # by a column only it has
Then Verify grid is loaded
When I use the grid in "secondGridContainer"   # by its container
Then Verify grid is loaded
When I use the only grid                       # forget the choice
```

The choice belongs to that window and lasts until you pick another grid, the window closes or loads another
app page in place (like Unique Window), or the scenario ends. Java code that calls `agGrid()` without a name follows it.

## When it fails

| Message | Fix |
|---|---|
| `2 grids on <url>: pick one by a column only it has ...` | name the grid: `agGrid("Header 1")`, or `I use the grid with column "Header 1"` |
| `2 grids have a 'Header 3' column on <url> ...` | use a column only one grid has, or `agGridIn(...)` |
| `2 grids in 'secondGridContainer' on <url> ...` | make that locator match an element that holds one grid only |
| `Expected the grid with the column 'Header 5' to be shown ...` | check the header text (case and spaces count), or open the tab that shows the grid first |
| `PricePage has no locator 'secondGridContaner' ...` | check the spelling, or add the locator field to the page object |

A grid in a hidden tab still counts as a grid. A grid nested inside another grid's row is not supported.

Examples that run without the app: [AgGridTwoGridsTest](../src/test/java/com/agenticqa/library/ui/aggrid/AgGridTwoGridsTest.java)
(by column) and [AgGridContainerTest](../src/test/java/com/agenticqa/library/ui/aggrid/AgGridContainerTest.java) (by element).
