# Grid checks: columns, filters, sorting

Three classes check what a user does with a grid's header, one per part, each reached from the grid:
[`AgGridColumns`](../src/main/java/com/agenticqa/library/ui/aggrid/AgGridColumns.java) (shown, width, resize),
[`AgGridFilters`](../src/main/java/com/agenticqa/library/ui/aggrid/AgGridFilters.java) (column filters) and
[`AgGridSorting`](../src/main/java/com/agenticqa/library/ui/aggrid/AgGridSorting.java) (sorting).

```java
AgGrid grid = pages.price().agGrid().waitUntilLoaded();
grid.columns().resize("Name", 40, null, null);
grid.filters().verify("Name", "Value A");
grid.sorting().verify(List.of("Id", "Name"));
windows.current().agGridIn("rightPanel").waitUntilLoaded().columns().verifyVisible(List.of("Name"));
```

The steps use the grid of the current window (or the one picked with "I use the grid ...", see
[multiple-grids.md](multiple-grids.md)). The header parts it needs are in
[`locators/ag-grid.json`](../src/main/resources/locators/ag-grid.json): `headerResize`, `headerFilterButton`,
`headerLabel`, `filterPopup`, `filterSearch`, `filterPanel...`, `filterClear`, `filterOperator...` and
`filterText` (AG Grid's classes). Failures are `AssertionError`s that name the
grid, the column and the values shown.

## Columns

```gherkin
Then Verify grid columns are shown
  | Name | Email |
When I resize the grid column "Name" by 40 pixels                              # must be wider than before
When I resize the grid columns by pixels                                       # each by the px under it
  | Name | Email |
  | 100  | -20   |
When I resize the grid column "Name" by 200 pixels, up to 250 pixels wide      # exactly 200 wider, at most 250
Then Verify grid column "Name" cannot be wider than 250 pixels
Then Verify grid column "Name" cannot be narrower than 60 pixels
```

**Resizing.** The number is how far the column's edge is dragged, in px, not the width it ends at. Without a limit
only the direction is checked: after a positive number the column must be wider than it was, after a negative one
narrower, by any amount. So a column 90 px wide with a maxWidth of 150, dragged by 100, passes at 150; one already
at 150 fails, as it cannot get wider. `0` fails: it would check nothing. With a limit ("up to 250 pixels wide") the
check is exact: the old width plus the px, kept within the limit, within 1 px.

| Java (`grid.columns()`) | What it does |
|---|---|
| `verifyVisible(List.of("Name", "Email"))` | every column is shown; the message names each missing one |
| `width("Name")` | the column's width in pixels |
| `resize("Name", 40, null, null)` | drags the column's resize handle and checks it is then wider (or narrower) than before; returns `{before, after}` |
| `resize("Name", 200, minWidth, maxWidth)` | the same with limits: the width must be exactly before + by, kept within them |
| `resize(Map.of("Name", 100, "Email", -20))` | each column by its own px, checked as without limits; fails once, naming every failure |
| `verifyMaxWidth("Name", 250)` / `verifyMinWidth("Name", 60)` | drags past the limit and checks the column stops there |

## Row values

```gherkin
Then Verify grid displays row details
  | Header 1 | Header 2 | Header 3 |
  | Item A   | 100      | 20       |
  | Item B   | 20       | 200      |
```

The first column names the column that finds each row (the row whose Header 1 is Item A); every other column is
checked in that row. Spaces are ignored and numbers compared by value (70 is 70.00); an empty cell expects an empty
cell. It runs "Verify {string} is {string} in grid rows matching" for each cell, so it stops at the first difference.

| Java (`grid`) | What it does |
|---|---|
| `verifyValue(Map.of("Header 1", "Item A"), "Header 2", "100")` | **one cell**: the Header 2 cell of every row matching shows 100; fails if no row matches. Step: "Verify {string} is {string} in grid rows matching" |
| `verifyRow(row)` | **one row, several cells**: the map's first entry finds the row, each other entry is checked with `verifyValue`. The step "Verify grid displays row details" calls it for each table row |
| `verifyRowWhoseKeyColumnHasNoHeader(row)` | **one row, when the column that names it has no header text**: the row showing the other values is found, and it must show the first value. `verifyRow` calls it when the first entry has no column name |

**A column with no header text.** Leave the table's top-left cell empty: the row showing the other values is found,
and it must show the first value.

```gherkin
Then Verify grid displays row details
  |        | Header 1 | Header 2 |
  | Item A | 100      | 20       |
```

**A date/time cell, when only the date is known.** `verifyRow`, `verifyValue` and `rows` compare the whole cell, so
they fail without the time. Find the row by the columns you know, then check that the cell contains the date. It keeps
looking until the date is shown, also when the cell shows `-` at first:

```java
Locator cell = grid.cells(Map.of("Header 1", "Item A"), "Header 2").first();
assertThat(cell).containsText("25/12/2026", new LocatorAssertions.ContainsTextOptions().setTimeout(30_000));
```

- `assertThat` is the one of `HealingAssertions`. Its error shows the expected and the actual text.
- `grid.values(...)` reads the cells once and does not wait: use it only when the value is there already.
- `.first()` checks one row only: add a column to the `Map` if several rows match.
- The row's place is looked up once. If the grid sorts itself again while waiting, another row may be checked.

**An icon whose name shows only on hover.** Hover over it and check the tooltip:

```java
grid.cells(Map.of("Header 1", "Item A"), "Header 2").first().locator("img").first().hover();
assertThat(grid.page().getByRole(AriaRole.TOOLTIP)).hasText("Valid");
```

- Use `hasText`, which compares the whole text. With `containsText`, "Invalid" passes a check for "valid".
- A tooltip without `role="tooltip"` needs its own selector: `locator(".its-class")`. To see its HTML, run
  `setTimeout(() => { debugger; }, 3000)` in the DevTools console and hover: the page freezes with the tooltip open.
- If the name is an attribute (`title`, `alt`), no hover is needed: `assertThat(icon).hasAttribute("alt", "Valid")`.
- Do not check an image's `src`: it is only the drawing, and changes when the icon is redrawn.

## Column filters

```gherkin
When I click the filter button of grid column "Name"
Then Verify grid header filter feature
  | Time  | Count |
  | 21:01 | 251   |
```

For each column: opens its filter, ticks only that value, checks the column shows only it, then clears the filter
again. It works with a plain checkbox list, AG Grid's set filter with **(Select All)** and a search box (the value
is searched for when the list does not show it), and tree lists (`treeitem`s).

The steps and methods are the same wherever the grid has its filters:

- **Filters side panel** (the grid's side bar has a **Filters** button): clicks **Filters**, opens the column with its
  **>**, clicks **Clear**, unticks **(Select All)**, types the value in the search box, ticks it, then closes the panel
  and checks the column in the grid.
  The column must have the same name in the panel as in the grid's header.
- **Header filters** (no such button): clicks the filter button in the column's header.

Which kind of filter the column has is seen once it is open:

- **List of values**: as above. `reset` ticks **(Select All)**; the same as **Clear**, but it also works
  where Clear only ticks the values and leaves the grid filtered (seen in a plain AG Grid 34).
- **Text filter** (an operator and a **Filter...** box): clicks **Clear**, chooses **Equals**, types the value. If
  **Equals** is not offered the operator stays (such as **Contains**), and the cells need only contain the value.
  `reset` empties the box.

| Java (`grid.filters()`) | What it does |
|---|---|
| `verify("Time", "21:01")` | filters the column, checks it shows only that value, and leaves the filter on |
| `reset("Time")` | takes the column's filter off |
| `verify(Map.of("Time", "21:01", "Count", "251"))` | checks each column on its own, resetting its filter after it (the step above) |
| `button("Name")` | what opens the column's filter: its **>** in the side panel (opened first), or its header's filter button |

## Sorting

```gherkin
Then Verify grid headers sorting functionality
  | Id     | Created  | Name | Code    |
  | number | date MDY | text | natural |
```

Each column is sorted ascending, then descending, by clicking its header, and the values read top to bottom must be
in that order. The second row (optional; empty or `auto` works the kind out) says how values compare:

| Kind | Compares | Examples |
|---|---|---|
| `number` | by value; commas, signs, currency and percent allowed | `1,250.50`, `-3`, `$20`, `15%` |
| `date` | by day and time; day first unless `date MDY` | `2026-01-31`, `31/01/2026`, `31 Jan 2026`, `27/05/2011 x1:06` |
| `time` | by time of day, also with a letter, seconds, am/pm, over 24 h | `K5:22`, `14:05:30`, `2:30 pm` |
| `text` | alphabetically, ignoring case and accents | `abc`, `Abd`, `Ébe` |
| `natural` | text with its numbers compared as numbers | `A1:3` before `A1:21`, `C3` before `C10` |

AG Grid sorts by changing each row's `row-index` without moving the rows in the page, so the values are read in
`row-index` order. A failure lists every value with the out-of-order pair marked:

```
the column 'Code' of the grid is not sorted ascending (as texts): value 1 "A1:3" comes before "A1:21"
Every value shown, top to bottom:
  1. "A1:3"   <- out of order
  2. "A1:21"   <- out of order
```

Java (`grid.sorting()`): `sort("Code", Direction.ASC, kind, order)`, `verifySorted(...)`, `verify(Map.of("Id", Kind.NUMBER))`,
`verify(List.of("Id", "Name"))`. The comparison rules are in [`SortOrder`](../src/main/java/com/agenticqa/library/ui/aggrid/SortOrder.java).

## Tests

[`AgGridChecksTest`](../src/test/java/com/agenticqa/library/ui/aggrid/AgGridChecksTest.java) runs every check on small grids in AG
Grid's markup, and [`SortOrderTest`](../src/test/java/com/agenticqa/library/ui/aggrid/SortOrderTest.java) the comparison rules; no
application needed.
