# Shared locators and one grid library: legacy framework vs agentic-qa-java

In the legacy framework, an element that was identical on every page (help button, dropdown menu and its `ul > li`
options, other app-shell buttons) had to be written once per page object: one shared locator did not work across
pages. In agentic-qa-java the same element is defined once, in a small component class under
[`pages/components/shared`](../src/main/java/com/agenticqa/pages/components/shared/) (`Buttons`, `Dropdowns`,
`DateTimeFields`, `Switches`, `Checkbox`, `Dialog`, `PageLoad`), reached from any page object through `shared()`, and works on every page and in every window. The same applies to grids: one AG Grid library,
[`AgGrid`](../src/main/java/com/agenticqa/library/ui/aggrid/AgGrid.java) plus
[`AgGridColumns`, `AgGridFilters` and `AgGridSorting`](../src/main/java/com/agenticqa/library/ui/aggrid/), replaces a grid object per page.

Scope: "Before" is the legacy framework: Playwright with a PageFactory, no Pages holder, no self-healing. "After" is
agentic-qa-java (Playwright, page objects under `com.agenticqa.pages`). Self-healing is not what makes shared locators
work here: they work the same with healing switched off. Selectors are shortened to the parts that matter; the legacy
code samples are illustrative.

## Before: legacy framework, one copy per page

Each page object declared its own locator for an element even when the element had the same properties on every
page. A single shared locator was tried and failed on the other pages, so the selector was copied under a new name per
page.

```java
// HomePage (legacy, illustrative)
addMasterButton = "button:has(span:text-is('Add Master'))";
addMasterOption = "ul li:has(span:text-is('Item A'))";
helpButton      = "button[aria-label='Help']";

// PricePage (legacy) - same DOM, new names
priceButton = "button:has(span:text-is('Price'))";
priceOption = "ul li:has(span:text-is('Item A'))";
helpButton  = "button[aria-label='Help']";

// CustomersPage (legacy) - and again
customerButton = ...; customerOption = ...; helpButton = ...;
```

The click logic was copied too: each page had its own "open the menu, click the option" code, with or without a
retry.

| Problem | Effect |
|---|---|
| Same selector in N page objects | A UI change to the menu or help button means N edits; missing one breaks only that page's tests |
| Different names for the same element | `addMasterButton`, `priceButton`, `customerButton`: readers cannot tell they are one component |
| Copied action logic | A fix for a flaky menu landed on one page only |
| New page = copy-paste | Every new page object started by copying the help, menu and option locators |

## After: agentic-qa-java, shared locators

The rule is now: if an element has the same properties (same tag, attributes and structure) on every page, it is
defined once and shared. Where it appears does not matter; what it is does.

```java
// pages/components/shared - the only definitions, one class per kind of component
Buttons:   public final Locator help;                             // button[aria-label='Help']
           public final Locator keyboardShortcutsButton, logoutButton;
           public final Locator back;                             // getByRole(BUTTON, "Back", exact)
           public Locator text(String text) { ... }               // any data-testid="button" button by its text
Dropdowns: public final Locator menuButton;                       // getByTestId("dropdown-menu-button"), whatever its text
           public Locator option(String text) { ... }             // getByRole(OPTION, name, exact) inside ul[aria-label='Dropdown Menu']
           public Locator filterInput(String label) { ... }       // a filter dropdown, by the label above it
DateTimeFields: public Locator part(String groupId, String type) { ... }   // the hour, minute, day ... part of a field
Switches:  public Locator byTestId(String testId) { ... }         // an on/off switch, by its data-testid
PageLoad:  public final Locator indicators;                       // spinners, progress bars, aria-busy
```

The text that differs per page (Add Master, Price, Customer) is a parameter, not a new locator. The action is shared
too: `shared().dropdowns().select(option)` opens the menu and clicks the option on any page. It reopens the menu once only if the
list closed by itself; if the list is open without the option it closes the menu and fails at once, listing the
options shown. The list and options never heal: an option is there or it is not.

```java
// any page object, any window
pages.home().shared().dropdowns().select("Item A");
pricePage.shared().dropdowns().select("Item B");
pricePage.shared().buttons().openHelp();
pages.home().shared().buttons().logout().verifyDisplayed();   // logout returns the login page
```

| Element | Before | After |
|---|---|---|
| Help button | a field in each page | `Buttons.help` |
| Keyboard shortcuts button | a field in each page | `Buttons.keyboardShortcutsButton` |
| Dropdown menu button | `addMasterButton`, `priceButton`, ... | `Dropdowns.menuButton` |
| Menu options (`ul > li`) | `addMasterOption(o)`, `priceOption(o)`, ... | `Dropdowns.option(o)` |
| Back button | a field in each page | `Buttons.back`, `shared().buttons().goBack()` |
| Right-click a unit button, pick an option of its list | per page | `shared().dropdowns().selectUnit("Value A", OptionUnit.EDIT)`; an option that opens a window: `selectUnitAndOpen("Value A", OptionUnit.VIEW, "Window Title")` (that window becomes current) |
| Text buttons (Log Out, role) | per page | `Buttons.text(text)` |
| Open menu and pick option | copied per page | `shared().dropdowns().select(o)` |
| Date and time fields | per page | `shared().dateTimeFields().enterTime(groupId, "17:02")`, `enterDate(groupId, "16/12/2025")` |
| Checkboxes | per page | `shared().checkbox().check(label)`, `uncheck(label)`, `isChecked(label)` |
| The open dialog | per page | `shared().dialog().waitUntilOpen()`, `verifyTitle(title)`, `verifyText(text)`, `clickContinue()`, `clickCancel()`, `verifyClosed()` |
| On/off switches | per page | `shared().switches().turnOff(testId)`, `turnOn(testId)`, `isOn(testId)`, `waitUntilReady(testId)` |

## Why a single locator failed in the legacy framework, and what we did

In Playwright, a locator belongs to the `Page` (browser window) it was created from, for its whole life. The legacy
framework created a shared locator once, with the window that existed then, and had no holder to give each window its
own page object. Price and Customer open in new windows, so the shared locator kept searching the home window and
found nothing. A copy inside `PricePage` worked only because `PricePage` was created with the Price window's `Page`.

The selector was never the problem. Playwright locators are already lazy in both frameworks (resolved at each
action), so stale elements were not the cause either. The cause was which window the locator was bound to.

| In the legacy framework | What we did in agentic-qa-java |
|---|---|
| **Shared locator bound once, to the first window.** It was created in one object (a common or base page) with the `Page` of the window open at that time, and stayed bound to it | Shared locators are not stored in a long-lived object. `shared()` builds `new SharedComponents(window(), healer())` on every call, and each component it hands out is built the same way, from the calling page object's own window, so `pricePage.shared().buttons().help` searches the Price window |
| **PageFactory, no Pages holder.** The factory created page objects on request, but nothing tracked which window each belonged to or reused them, so there was no right window to bind a shared locator to | [`Pages`](../src/main/java/com/agenticqa/pages/Pages.java) is the holder: `pages.home()`, `pages.price()` return the scenario's page objects, created once through `PageComponentFactory` and kept in the scenario's session |
| **New windows not mapped to page objects.** After a click opened the Price window, code had to find the new `Page` and build the page object by hand | [`WindowNavigator.switchToWindow(Window.PRICE_BOOKING)`](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) opens the window, finds its `Page`, creates `PricePage` with that `Page` and registers it, so `pages.price()` and its `shared()` both run in the Price window |
| **Page text inside the selector.** The menu button selector held `'Add Master'`; the same button says Price or Customer elsewhere | The text is a parameter: `dropdowns().option(text)`, `buttons().text(text)`. `dropdowns().menuButton` is `getByTestId("dropdown-menu-button")`, whatever its text |
| **Broad `ul > li`.** On a page with two lists, Playwright's strict mode fails, or the wrong item is clicked | Scoped and exact: `getByRole(OPTION)` named exactly "Item A", inside `ul[aria-label='Dropdown Menu']`, matches only the dropdown menu's option with exactly that text |

The first three rows are the main reason; the last two made a shared locator fail even in the right window.
Self-healing plays no part: with it switched off, `HealingPage` hands back the plain Playwright locator and sharing
still works.

```java
// legacy: shared locator created once, with the home window's Page
CommonPage common = PageFactory.create(CommonPage.class, homeWindow);
// ... a click opens the Price window (a new Page) ...
common.helpButton.click();        // still searches the home window: not found

// agentic-qa-java: bound to the caller's window on every call
PricePage price = windows.switchToWindow(Window.PRICE_BOOKING); // PricePage built on the Price window
price.shared().buttons().help.click();                              // searches the Price window
price.shared().dropdowns().select("Item A");                           // same shared menu, Price window
```

## Architecture: before vs after

Both frameworks use Playwright and have the same layers: steps, page objects, locator definitions, window binding,
browser windows. Three things change: a Pages holder and WindowNavigator give each window its own page object, locator
definitions go from one copy per page to one shared definition plus page-only fields, and a shared locator is bound to
the caller's window on every call instead of once.

**Before: legacy framework**

```mermaid
flowchart TB
    S["Steps, PageFactory (no Pages holder)"]
    S --> HP["HomePage<br/>own copies"]
    S --> PP["PricePage<br/>own copies"]
    S --> CP["CustomersPage<br/>own copies"]
    HP --> HL["home locators<br/>help, menu, li<br/>'Add Master'"]
    PP --> PL["price locators<br/>help, menu, li<br/>'Price'"]
    CP --> CL["customer locators<br/>help, menu, li<br/>'Customer'"]
    HL & PL & CL --> B["Binding: shared locator made once<br/>with the home window's Page, kept for life<br/>no page object per window to rebind it"]
    B --> HW["Home window<br/>locators bound here"]
    B -. "home locators miss it" .-> PW["Price window"]
```

**After: agentic-qa-java**

```mermaid
flowchart TB
    S["Steps, Pages holder, WindowNavigator"]
    S --> HP["HomePage<br/>+ shared()"]
    S --> PP["PricePage<br/>+ shared()"]
    S --> CP["CustomersPage<br/>+ shared()"]
    HP & PP & CP --> F["Page fields<br/>grid, form fields (page-only)"]
    HP & PP & CP -- "shared()" --> SE["SharedComponents<br/>buttons(), dropdowns()<br/>dateTimeFields(), switches()<br/>checkbox(), dialog(), pageLoad()"]
    F & SE --> B["Binding: per call, caller's window<br/>shared() uses the page object's window()<br/>WindowNavigator: one page object per window"]
    B --> HW["Home window<br/>shared() bound here"]
    B --> PW["Price window<br/>shared() bound here"]
```

In the legacy framework, a shared locator was created once with the home window's Page, so it never reached the Price
window, and each page got its own copy instead. In agentic-qa-java, every page calls `shared()`, so one
set of components serves all pages, bound on each call to whichever window the page is in.

## Design

Every page object reaches the shared elements through one method, `shared()`, bound to its own window and healer.

| Part | Role |
|---|---|
| `PageComponent.shared()` | Default method on every page object: `new SharedComponents(window(), healer())`, so the shared components run in that page's window |
| [`SharedComponents`](../src/main/java/com/agenticqa/pages/components/shared/SharedComponents.java) | The entry point: `buttons()`, `dropdowns()`, `dateTimeFields()`, `switches()`, `checkbox()`, `dialog()`, `pageLoad()`; each returns a new component bound to the same window |
| `Buttons` | `help`, `keyboardShortcutsButton`, `back`, `logoutButton`, `goBack()` (click, then wait until loaded), `text(text)`, `role(role)`, `openHelp()` (returns the help page), `verifyHelp(header)` (open, check the h1, close), `openKeyboardShortcuts()`, `logout()` (returns the `LoginPage`), `clickAndWait(text)`, `clickAndWaitForClose(text)` |
| `Dropdowns` | the menu: `menuButton`, `option(text)`, `select(text)` (with the reopen-once retry), `selectAndWait(text)`; the filter dropdowns: `filterInput(label)`, `openFilter(label)`, `filterValue(label)`; any dropdown field, a dropdownV2, a button dropdown (`menu-container`) or a React Aria select (`hidden-select-container`): `selectByTestId(testId, value)`, `selectByLabel(label, value)` |
| `DateTimeFields` | fields made of separate parts (`data-type="hour"` or `data-cy="hour"` ...), by the id of the `role=group` around them, or of an element around only that group when its own id is generated (`react-aria...`): `enterTime(groupId, "17:02")`, `enterDate(groupId, "16/12/2025")`, `group(groupId)`, `part(groupId, "hour")`. For a field without a usable id, pass a locator of the element around its parts instead of the id: `enterTime(page.locator(".item-field"), "17:02")`. Both `enter` methods check the field shows the value. Never healed |
| `Checkbox` | checkboxes of both kinds (React Aria's `data-v2="checkbox"` and `.checkbox-container`), by their label's whole text: `check(label)` and `uncheck(label)` click the label only when the state differs, then check the input's state; `verifyChecked(label)` and `verifyUnchecked(label)` wait for that state and fail otherwise, without clicking; `isChecked(label)` only looks; `byLabel(label)` is the checkbox input itself |
| `Dialog` | the open dialog, of either kind (`role="dialog" data-slot="dialog"`, or `data-testid="modal-box"` with the class `show`): `waitUntilOpen()` waits for it to appear, `waitUntilOpen(timeoutMs)` with its own wait; `verifyTitle(title)` checks its h1, `verifyText(text)` its first paragraph; `clickContinue()` and `clickCancel()` find their button by the end of its `data-testid` (`continue-button`, `cancel-button`), else by its name, and `click(button)` by its name, only inside the dialog; `verifyClosed()` waits until it is gone |
| `Switches` | on/off switches (React Aria Switch), by their `data-testid`, on the switch or on an element around it: `turnOff(testId)` and `turnOn(testId)` click the switch's label only when it is in the other state, then check its state (the input inside, `data-selected`, `aria-checked` or `aria-pressed`); `isOn(testId)` only looks; `waitUntilReady(testId)` waits until it is shown and enabled, `turnOn(testId, timeoutMs)`, `turnOff(testId, timeoutMs)` and `waitUntilReady(testId, timeoutMs)` have their own wait, for a slow switch; `byTestId(testId)`. Never healed. A switch without a `data-testid`, by the text beside it: `turnOnByLabel(label)`, `turnOffByLabel(label)` (they click again when the app ignored the click, and stop when a dialog opens), `isOnByLabel(label)`, `byLabel(label)` |
| `PageLoad` | `indicators`, `waitUntilReady()`, which every `verifyDisplayed` ends with, and `clickAndWait(locator)`: a click that loads a page, then `waitUntilReady()`; `clickAndWaitForClose(locator)`: a click that closes the window; `isReady()` only looks, without waiting or failing. Never healed |
| `HealingPage.of(page, healer, this)` | Called in the constructor of `Buttons` and `Dropdowns`, whose elements heal (the menu's list and options do not); the owner is the component, so each element's key (for example `Buttons.help`) is the same from every page |
| [`UiAssertions`](../src/main/java/com/agenticqa/library/ui/UiAssertions.java) | Static TestNG checks for any window or element: `assertVisible`, `assertTitle` |

Shared locators are written in Java, in these classes; there is no JSON file for them. The only locator file left is the
grid's, [`ag-grid.json`](../src/main/resources/locators/ag-grid.json).

A page object's own fields stay in the page object. Only elements whose properties match across pages move to
a component in `pages/components/shared`. The application's own components (one module's, like a zone picker) go
in `pages/components`, next to `shared/`.

## Benefits

One definition per element means one place to fix, one name to learn and one behaviour on every page.

| Benefit | How |
|---|---|
| One fix for a UI change | If the help button or the menu `ul > li` markup changes, its component (`Dropdowns`, `Buttons` ...) is the only file to edit; every page picks it up |
| Less code | Page objects keep only locators that are really theirs; new pages get help, menu, options and text buttons for free through `shared()` |
| Same name everywhere | `dropdowns().option("Item A")` reads the same on the home page and the Price window, in code and in step definitions |
| Same behaviour everywhere | The reopen-once retry in `Dropdowns.select` and the `PageLoad.waitUntilReady()` check run on every page, not only the page that got the fix |
| Works in any window | Each component is bound to a `Page`, so the same locators work in the home window and in windows the app opens (`pricePage.shared().buttons().openHelp()`) |
| Easier review and scanning | Duplicate selectors no longer exist to be found; a reviewer sees a new shared element in one file |
| Extra in agentic-qa-java: healing | The key of a shared element that heals is the same on every page, like `Buttons.help`, so the self-healing feature (which the legacy framework does not have) keeps one fingerprint per shared element. Not needed for sharing to work, but a heal learned on one page then helps all pages |

## Guidelines: share or keep on the page

Share a locator when its properties match on every page; keep it in the page object when they do not, even if the
element looks similar.

| Share it in `pages/components/shared` when | Keep it in the page object when |
|---|---|
| The selector is identical on every page (same tag, attributes, structure) | The markup differs, even if it looks alike |
| Only a visible text differs: make the text a parameter | The element exists on one page only |
| The element is part of the app shell (header, help, menus, log out) | The meaning is page-specific (a grid column, a form field) |
| The same action is needed on every page | The page needs its own wait or behaviour |

Example of keeping one on the page: `PricePage.dropdownOption` finds `ul.dropdownK5 li:has(p ...)`, a different list
component from the shared menu, an option by role inside `ul[aria-label='Dropdown Menu']`. Same idea, different properties, so it
stays on `PricePage`.

To add a shared element:

1. Check that the selector matches on at least two pages, in each window it appears in.
2. Add it to its component (`Buttons`, `Dropdowns` ...) as a `public final Locator` set in the constructor, or
   as a method when it takes a text. A new kind of piece gets its own class in `pages/components/shared` and one method on
   `SharedComponents`.
3. Put the actions on it in the same component class.
4. Remove the page-level copies and point their callers at `shared()`.

## Grids: one AG Grid library for every page

Every page's grid is now handled by one AG Grid library, `AgGrid` plus its `columns()`, `filters()` and `sorting()`, instead of a separate grid
object per page. The legacy framework had a grid object per page; agentic-qa-java has one, and every page object
reaches it through `agGrid()`.

### Before: legacy framework, a grid object per page

Each page with a grid or table had its own grid class or methods: its own row and cell selectors, its own "find row",
"get cell", sort and filter code, and its own wait for the grid to load. The grids were all AG Grids with the same
markup, but the code was written again for each page.

```java
// legacy (illustrative)
class PriceGrid    { Locator row(String v) {...} Locator cell(int row, int col) {...} void sortBy(...) {...} }
class CustomerGrid { Locator row(String v) {...} Locator cell(int row, int col) {...} void sortBy(...) {...} }
class HomeGrid     { ... }   // and again
```

| Problem | Effect |
|---|---|
| One grid object per page | A change to the grid markup or a fix to a wait means editing every grid class |
| Cells by column position | Moving or hiding a column broke the tests |
| Grid steps per page | `Verify Price grid ...`, `Verify Customer grid ...`: the same check written once per page |
| Different behaviour per page | One grid class waited for the loading overlay, another did not; sorting and filtering checks differed |

### After: agentic-qa-java, one grid solution

| Part | What it does |
|---|---|
| `AgGrid` | Finds things in one grid: `waitUntilLoaded()`, `rows(match)`, `cells(match, header)`, `cellIn(row, header)`, `values(match, header)`, `columnValues(header)`, `contains(header, value)`, `elements(match, "checkbox")`, `root()`. Checks them too: `verifyValue(match, header, expected)`, `verifyRow(row)` |
| `AgGridColumns` (`grid.columns()`) | `verifyVisible`, `width`, `resize`, `verifyMaxWidth` / `verifyMinWidth` |
| `AgGridFilters` (`grid.filters()`) | `button`, `verify` (one column, filter left on, or a map), `reset` |
| `AgGridSorting` (`grid.sorting()`) | `sort`, `verifySorted`, `verify` (both directions, each column) |
| [`locators/ag-grid.json`](../src/main/resources/locators/ag-grid.json) | AG Grid's standard selectors, once: `root` (`.ag-root-wrapper`), `headerCell`, `row`, `cell`, `loadingOverlay`, filter and resize parts |
| [`AgGridSteps`](../src/test/java/com/agenticqa/steps/aggrid/AgGridSteps.java) | One set of grid steps for every window: `Verify grid is loaded`, `Verify grid column ... contains ...`, `Verify grid displays row details`, `I use the grid with column ...` |

Columns are found by header text, not position, and rows by the values they show:

```java
AgGrid grid = pricePage.agGrid().waitUntilLoaded();
grid.rows(Map.of("Header 1", "Value A"));                     // rows showing Value A in Header 1
grid.values(Map.of("Header 1", "Value A"), "Header 2");      // what Header 2 shows in those rows
grid.elements(Map.of("Header 1", "Value A"), "checkbox");    // checkboxes in those rows
grid.sorting().verifySorted("Header 2", Direction.ASC, Kind.TEXT, null);

customersPage.agGrid().contains("Header 3", "Value C");         // same class, another page
```

### Grid architecture: before vs after

**Before: legacy framework**

```mermaid
flowchart TB
    PS["PriceSteps<br/>own steps"] --> PP["PricePage<br/>own grid code"] --> PG["PriceGrid<br/>row(value), cell(row, col)<br/>sortBy(...), own waits"] --> PW["AG Grid<br/>Price window"]
    CS["CustSteps<br/>own steps"] --> CP["CustomersPage<br/>own grid code"] --> CG["CustomerGrid<br/>row(value), cell(row, col)<br/>sortBy(...), own waits"] --> CW["AG Grid<br/>Customer window"]
    HS["HomeSteps<br/>own steps"] --> HP["HomePage<br/>own grid code"] --> HG["HomeGrid<br/>row(value), cell(row, col)<br/>sortBy(...), own waits"] --> HW["AG Grid<br/>Home window"]
```

**After: agentic-qa-java**

```mermaid
flowchart TB
    S["AgGridSteps, one set for every window<br/>windows.current().agGrid()"]
    S --> PP["PricePage<br/>window()"]
    S --> CP["CustomersPage<br/>window()"]
    S --> HP["HomePage<br/>window()"]
    PP & CP & HP --> G["PageComponent.agGrid(), inherited<br/>agGrid(column), agGridIn(container); pick per window"]
    G --> L["AgGrid<br/>rows, cells, values, elements, columnValues<br/>waitUntilLoaded(), selectors: ag-grid.json"]
    L -- "columns(), filters(), sorting()" --> A["AgGridColumns, AgGridFilters, AgGridSorting<br/>resize, visible, filter, sort"]
    L & A --> W["AG Grid in the caller's window<br/>every lookup stays inside one grid root"]
```

Before, each page had its own steps, grid class and selectors for the same AG Grid. After, one set of steps asks the
current page object for `agGrid()`, and every page object hands the same `AgGrid` its own window.

### How one grid object works with different page objects

The grid never depends on which page object it is used from. It needs only the browser window (`Page`) and the
healer, and every page object can give those. Six pieces make that work.

1. **The grid takes a window, not a page class.** `new AgGrid(Page page, Healer healer)` has no `PricePage` or
   `CustomersPage` parameter. Any page object passes its own `window()`, so the grid searches that page's window, just
   like `shared()` for shared locators.
2. **`agGrid()` is a default method on `PageComponent`.** Every page object implements
   [`PageComponent`](../src/main/java/com/agenticqa/pages/PageComponent.java), so `pricePage.agGrid()`,
   `customersPage.agGrid()` and `pages.home().agGrid()` all exist without a line of grid code in those classes. They
   return the same `AgGrid` type bound to their own window.
3. **Steps use the current page object through the interface.** `AgGridSteps` calls `windows.current().agGrid()`.
   `WindowNavigator.current()` returns a `PageComponent` (the page object of the window the scenario is on), so one
   step class works on the Price, Customer or any other window. No step per page.
4. **Columns by header text, rows by value.** `headerCell` finds the header showing the text and reads its AG Grid
   `col-id`; cells are `.ag-cell[col-id=...]` and rows are matched by `row-index`, including pinned parts. No column
   positions, so the same code fits every grid's columns.
5. **Every lookup stays inside one grid root.** The library searches only inside its `.ag-root-wrapper`. With several
   grids in a window, pick one: `agGrid("Header 1")` (a column only that grid has) or `agGridIn("firstGrid")` (a container
   locator of the page). Steps: `I use the grid with column ...`, `I use the grid in ...`. The pick is kept per window
   in the scenario's `TestSession`, so each window remembers its own grid (see [multiple-grids.md](multiple-grids.md)).
6. **Page-specific grid checks build on the shared grid.** A check only one page needs stays in its page object but
   uses `agGrid()`: `PricePage.verifySelectionShown` calls `agGrid().cells(match, header)`, and `HomePage.selectRole`
   clicks Select in the role's row of `agGrid("Role")`. Markup lives in `ag-grid.json`, so a grid change is one edit.

```java
// PageComponent: every page object inherits these
default AgGrid agGrid()                       // the window's grid, or the one picked for it
default AgGrid agGrid(String column)          // the grid with this column
default AgGrid agGridIn(String containerName) // the grid inside a locator of this page, by its name
default AgGrid agGridIn(Locator container, String name) // the same, with the locator itself

// AgGridSteps: one step for every window
@Then("Verify grid column {string} contains {string}")
public void columnContains(String header, String value) {
    assertTrue(windows.current().agGrid().contains(header, value), ...);   // Price, Customer, any window
}
```

## The building blocks that make sharing possible

Shared locators and one grid library work because every page object is created on the right window, kept for the
scenario, and given the same common methods. Each class below does one part of that.

| Class | Its part in sharing |
|---|---|
| [`TestSession`](../src/main/java/com/agenticqa/core/TestSession.java) | One per scenario: holds the browser `Page`, the healer, the page objects (one per type) and the grid picked per window. Page objects are created on its `Page`, or on the window `WindowNavigator` opened. Static code finds the session of its own thread (`TestSession.current()`), so parallel scenarios never share pages or locators |
| [`PageComponent`](../src/main/java/com/agenticqa/pages/PageComponent.java) | The interface every page object implements: `window()` and `healer()`, plus default `shared()`, `agGrid()` and `verifyDisplayed()`. Common behaviour is written once and inherited, and code can work with "any page" as a `PageComponent` |
| [`PageComponentFactory`](../src/main/java/com/agenticqa/pages/PageComponentFactory.java) | Creates each page object once per scenario through its `(Page, Healer)` constructor and stores it in `TestSession`, so the same instance, bound to the right window, comes back every time |
| [`Pages`](../src/main/java/com/agenticqa/pages/Pages.java) | The holder the legacy framework lacked: `pages.home()`, `pages.price()` give steps the scenario's page objects, so steps never build page objects or pass windows by hand |
| [`Window`](../src/main/java/com/agenticqa/pages/window/Window.java) | The app's windows in one enum: each one's dropdown text (also its title, except Home) and its page object class, so a newly opened window maps to the right page object type |
| [`WindowNavigator`](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | Opens or switches to a window, finds its `Page`, builds the page object on it and registers it in the session. `current()` returns the page object of the window steps are on, so shared and grid steps work on any window |
| `SharedComponents` and `pages/components/shared`, `UiAssertions` | The single definition of shared elements and their actions, and the shared checks; bound to whichever window they are given |
| `AgGrid` (with `AgGridColumns`, `AgGridFilters`, `AgGridSorting`), `ag-grid.json` | The single grid solution; takes a window, not a page class |
| [`LocatorRepository`](../src/main/java/com/agenticqa/library/ui/locators/LocatorRepository.java) | Reads `ag-grid.json`, the grid's selectors, once per run. Shared and page locators do not use it: they are Java fields and methods |
| Playwright `Locator` | A lazy query resolved at each action, so one definition always finds the element showing now |
| `HealingPage`, `Healer` (optional) | Not needed for sharing; with healing on, a shared element that heals keeps one fingerprint for every page |

Together: `TestSession` keeps the scenario's page objects, `PageComponentFactory` and `WindowNavigator` bind each one
to its own window, and `PageComponent` gives every one `shared()` and `agGrid()`. So one definition runs in whichever
window the caller is in.
