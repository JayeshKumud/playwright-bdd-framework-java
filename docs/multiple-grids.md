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
AgGrid first = pages.price().agGrid("Header 1").waitUntilLoaded();        // the grid with a Header 1 column
AgGrid second = pages.price().agGridIn("secondGrid").waitUntilLoaded();   // the grid inside the secondGrid element
```

`secondGrid` is a locator field of the page object, here `PricePage`:

```java
public final Locator secondGrid;

// in the constructor
this.secondGrid = this.plainPage.locator("#second-grid");   // the element around one grid only
```

From there everything works as with one grid, and never touches the other grid's rows.

## Every `AgGrid` function in one line

```java
// the grid
grid.waitUntilLoaded();                          // waits for the header and rows; fails if no grid, or several
grid.root();                                     // the grid element, for anything not in this list
grid.name();                                     // the grid's name in error messages, like "the grid"
grid.page();                                     // the browser window the grid is in

// rows: match = Map.of("Header 1", "Value A"); give more columns to narrow it down
grid.rows(match);                                // the rows showing all those values; waits, fails if none
grid.cells(match, "Header 2");                   // the Header 2 cells of those rows
grid.cellIn(row, "Header 2");                    // the Header 2 cell of a row you already have
grid.values(match, "Header 2");                  // the texts of those cells, as a list
grid.elements(match, "button");                  // checkbox, radio, button, link, input, dropdown, image or CSS
grid.elements(match, "button", "Header 2");      // the same, only inside the Header 2 column

// columns
grid.contains("Header 1", "Value A");            // true if the column shows the value; waits for it
grid.columnValues("Header 1");                   // every text the column shows, top to bottom
grid.cell("Header 1", "Value A");                // the column's cells with this value; does not wait
grid.cellWithValue("Value A");                   // cells with this value in any column; does not wait
grid.headerCell("Header 1");                     // the column's header cell
grid.columnId("Header 1");                       // AG Grid's own id of the column (col-id)

// checks
grid.verifyValue(match, "Header 2", "100");      // Header 2 shows 100 in every matching row (100 = 100.00)
grid.verifyRow(row1);                            // the first entry finds the row, the others are checked
grid.verifyRowWhoseKeyColumnHasNoHeader(row2);   // the same, when the first column has no header text
AgGrid.sameValue("70", "70.00");                 // true: spaces ignored, numbers compared by value

// header parts, see grid-checks.md
grid.columns();                                  // columns shown, width, resize
grid.filters();                                  // column filters
grid.sorting();                                  // sorting

// used by the library itself
AgGrid.partSelector("filterPopup");              // a selector from ag-grid.json, or null if it is not there
```

`verifyRow` takes the columns in order, so use a `LinkedHashMap` or a Cucumber table row. Columns, filters and sorting
are explained in [grid-checks.md](grid-checks.md).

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
When I use the grid in "secondGrid"            # by the element around it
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
| `2 grids in 'secondGrid' on <url> ...` | make that locator match the element around one grid only |
| `Expected the grid with the column 'Header 5' to be shown ...` | check the header text (case and spaces count), or open the tab that shows the grid first |
| `PricePage has no locator 'secondGrd' ...` | check the spelling, or add the locator field to the page object |

A grid in a hidden tab still counts as a grid. A grid nested inside another grid's row is not supported.

Examples that run without the app: [AgGridTwoGridsTest](../src/test/java/com/agenticqa/library/ui/aggrid/AgGridTwoGridsTest.java)
(by column) and [AgGridContainerTest](../src/test/java/com/agenticqa/library/ui/aggrid/AgGridContainerTest.java) (by element).
