# Grid checks: columns, filters, sorting

[`GridActions`](../src/main/java/com/agenticqa/ui/GridActions.java) checks what a user does with a grid's header:
the columns shown and their widths, the header filters, and sorting. Get it from any grid:

```java
GridActions actions = pages.price().grid().waitUntilLoaded().actions();
GridActions other   = windows.current().gridIn("rightPanel").waitUntilLoaded().actions();
```

The steps use the grid of the current window (or the one picked with "I use the grid ...", see
[multiple-grids.md](multiple-grids.md)). The header parts it needs are in
[`locators/grid.json`](../src/main/resources/locators/grid.json): `headerResize`, `headerFilterButton`,
`headerLabel`, `filterPopup` and `filterSearch` (AG Grid's classes). Failures are `AssertionError`s that name the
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

| Java | What it does |
|---|---|
| `verifyColumnsVisible(List.of("Name", "Email"))` | every column is shown; the message names each missing one |
| `columnWidth("Name")` | the column's width in pixels |
| `resizeColumn("Name", 40, null, null)` | drags the column's resize handle and checks it is then wider (or narrower) than before; returns `{before, after}` |
| `resizeColumn("Name", 200, minWidth, maxWidth)` | the same with limits: the width must be exactly before + by, kept within them |
| `resizeColumns(Map.of("Name", 100, "Email", -20))` | each column by its own px, checked as without limits; fails once, naming every failure |
| `verifyMaxWidth("Name", 250)` / `verifyMinWidth("Name", 60)` | drags past the limit and checks the column stops there |

## Row values

```gherkin
Then Verify grid rows show
  | Header 1 | Header 2 | Header 3 |
  | Item A   | 100      | 20       |
  | Item B   | 20       | 200      |
```

The first column names the column that finds each row (the row whose Header 1 is Item A); every other column is
checked in that row. Spaces are ignored and numbers compared by value (70 is 70.00); an empty cell expects an empty
cell. Every row is checked, then the step fails once, naming each missing row and each cell that differs. The step
does the assertions itself, on `GridLibrary.values(match, header)` and `GridLibrary.sameValue(actual, expected)`.

## Header filters

```gherkin
When I click the filter button of grid column "Name"
Then Verify grid header filter feature
  | Time  | Count |
  | 21:01 | 251   |
```

For each column: opens its filter, ticks only that value, checks the column shows only it, then clears the filter
again. It works with a plain checkbox list, AG Grid's set filter with **(Select All)** and a search box (the value
is searched for when the list does not show it), and tree lists (`treeitem`s). Java: `verifyFilter("Time", "21:01")`,
`verifyFilters(Map.of(...))`, `filterButton("Name")`.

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

Java: `sortColumn("Code", Direction.ASC, kind, order)`, `verifySorted(...)`, `verifySorting(Map.of("Id", Kind.NUMBER))`,
`verifySorting(List.of("Id", "Name"))`. The comparison rules are in [`SortOrder`](../src/main/java/com/agenticqa/ui/SortOrder.java).

## Tests

[`GridActionsTest`](../src/test/java/com/agenticqa/ui/GridActionsTest.java) runs every check on small grids in AG
Grid's markup, and [`SortOrderTest`](../src/test/java/com/agenticqa/ui/SortOrderTest.java) the comparison rules; no
application needed.
