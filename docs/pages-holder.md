# Why steps get page objects from `Pages`

[Pages](../src/main/java/com/agenticqa/pages/Pages.java) is the one place where steps get their page objects from.
You never write `new PricePage(...)` in a step: you ask `pages.price()`, and `Pages` gives you the right object.

```java
public class PriceSteps {

    private final Pages pages;

    /** Pico gives every step class the same Pages for the scenario. */
    public PriceSteps(Pages pages) {
        this.pages = pages;
    }

    @When("I check the bookings")
    public void checkBookings() {
        pages.price().checkGridRow("Header 1", "Value A", "Select");
    }
}
```

This page explains what you gain from that, one point at a time. How it works line by line is in
[page-components.md](page-components.md).

## 1. One object per page, in every step class

**In short:** every step class that asks for `pages.price()` in a scenario gets the same `PricePage` object.

A scenario often uses several step classes: one opens the window, another checks the grid. They all share one
`PricePage`, so they all work on the same window.

```java
// WindowSteps
windows.switchToWindow(Window.PRICE_BOOKING);      // builds PricePage on the Price window and stores it

// PriceSteps, a different class, a later step
pages.price().openFilter();                        // the same PricePage, the same Price window
```

**Without it,** each step class builds its own copy, and you can never be sure two steps work on the same window.

## 2. Always the right window

**In short:** a page object always searches the window it belongs to.

In Playwright, every locator belongs to one browser window. When the app opens Price Booking in a new window,
`WindowNavigator` builds `PricePage` on **that** window and puts it in the scenario's store. After that,
`pages.price()` returns this one, so `pages.price().filterButton` searches the Price window.

```java
windows.switchToWindow(Window.PRICE_BOOKING);      // opens the window and builds PricePage on it
pages.price().filterButton.click();                // searches the Price window: found
```

**Without it,** a step easily builds the page object on the first window:

```java
PricePage price = new PricePage(session.page(), session.healer());   // session.page() is the FIRST window
price.filterButton.click();                                          // searches the home window: not found
```

This is exactly why shared locators failed in the old framework, see [shared-locators.md](shared-locators.md).

## 3. No `new` in steps

**In short:** steps don't need to know how a page object is built.

Every page object needs the browser window and the healer: `new PricePage(page, healer)`. That line is written once,
in [PageComponentFactory](../src/main/java/com/agenticqa/pages/PageComponentFactory.java), and steps just ask by name.

```java
// with Pages
pages.price().openFilter();

// without Pages: every step must find the window and the healer itself
new PricePage(session.page(), session.healer()).openFilter();
```

If a page object ever needs something more in its constructor, only the factory changes, not every step.

## 4. Created only when used

**In short:** a page object is built the first time someone asks for it, never before.

A scenario that only uses the home page builds `HomePage` and nothing else. `CustomersPage`, `PricePage` and the others
are never built, so they cost nothing.

```java
pages.home().selectRole("Admin");    // first call: HomePage is built now
pages.home().verifyDisplayed();      // second call: the same HomePage, not built again
```

## 5. Safe when scenarios run in parallel

**In short:** two scenarios running at the same time never share a page object.

The page objects are kept in the scenario's [TestSession](../src/main/java/com/agenticqa/core/TestSession.java). Each
scenario has its own session, its own browser and its own page objects.

```text
scenario A, thread 1:  pages.price()  ->  PricePage on A's browser window
scenario B, thread 2:  pages.price()  ->  another PricePage, on B's browser window
```

**Without it,** a shared `static PricePage price` would let scenario B click in scenario A's browser.

## 6. Nothing to clean up

**In short:** when the scenario ends, its page objects end with it.

They live in the scenario's session, and Pico throws the session away after the scenario. The next scenario starts with
no page objects at all, so you never get a page object that still points to a closed browser.

**Without it,** a static cache of page objects must be cleared after every scenario, and forgetting it causes errors in
the next scenario that are hard to understand.

## 7. Easy to find

**In short:** type `pages.` and the editor lists every page in the app.

```java
pages.home()
pages.login()
pages.price()
pages.customers()
pages.unique()
pages.instLogger()
pages.get(SomePage.class)    // any window page that has no method here yet
```

## Window pages and components

**In short:** only the page of a window comes from `Pages`. A part of a page in its own class (a component) is
created by the page that shows it, so it always searches that page's window.

| Kind | Example | Created by | Its window |
|---|---|---|---|
| **Window page** | a page of the first window, listed in `PageComponentFactory.FIRST_WINDOW_PAGES` (`LoginPage`, `RolePage`, `HomePage`), or of the `Window` enum (`PricePage`) | `Pages` (`WindowNavigator` for a window it opened) | the window it was opened in |
| **Component** | `ChartComponent`, a panel or dialog of a page | its page: `component(ChartComponent.class)` | its page's window |
| **Component of a component** | `DateRangePanel` inside `ChartComponent` | its component: `component(DateRangePanel.class)` | the same window, passed all the way down |

```java
// ItemsPage, a window page: its parts are methods
public ChartComponent chart() {
    return component(ChartComponent.class);       // ItemsPage's window and healer
}

// ChartComponent, a component: its own parts the same way
public DateRangePanel dateRange() {
    return component(DateRangePanel.class);       // still ItemsPage's window
}

// a step, through the window page
pages.items().chart().dateRange().enterStart("00:25");

// a step used on several windows: the window the scenario is on now
pages.onCurrentWindow(DateRangePanel.class).enterStart("00:25");
```

- **The same component class works on any page.** `pages.items().chart()` and `pages.price().chart()` are two
  copies, each on its own page's window.
- **A component keeps no state.** `component(...)` makes a new, light object each time (it holds only locators);
  a value a later step needs goes in `ScenarioContext`.
- **A new page of the first window** (reached by clicking or navigating, without `switchToWindow`, like a role
  choice page) goes in `FIRST_WINDOW_PAGES`; a page of another window goes in the `Window` enum.
- **`Pages` refuses a component.** `pages.get(ChartComponent.class)` fails with "ChartComponent is a component, not
  the page of a window ...", naming `component(...)` and `onCurrentWindow(...)`. Kept in `Pages`, it would be
  built on the scenario's first window and find nothing on any other.
- **A shortcut for steps** is a `Pages` method that goes through the window page:
  `public ChartComponent chart() { return items().chart(); }`.

A worked example is in [pages/instlogger](../src/main/java/com/agenticqa/pages/instlogger): the window page
`TestInstLoggerPage` (`Window.INST_LOGGER`, `pages.instLogger()`) has the component `TestEditor`, which has the
components `TestGMComponent` (reads chart data) and `TestRightPanel` (enters a time). Steps reach them with
`pages.instLogger().editor().rightPanel()` or the shortcut `pages.testEditor().rightPanel()`;
[InstLoggerPageTest](../src/test/java/com/agenticqa/pages/instlogger/InstLoggerPageTest.java) shows that all of
them use the Inst Logger window.

## Two things to remember

**Open a window before you use its page.** `pages.price()` before the Price window is open builds `PricePage` on the
first window, and its locators find nothing:

```java
windows.switchToWindow(Window.PRICE_BOOKING);   // first
pages.price().openFilter();                     // then
```

**A new page object needs one method in `Pages`:**

```java
/** The Items window; open it first with windows.switchToWindow(Window.ITEMS). */
public ItemsPage items() {
    return get(ItemsPage.class);
}
```

Until it has one, `pages.get(ItemsPage.class)` works too, once `ItemsPage` is in the `Window` enum (a page with no
window of its own is a component: see above). How to write the page object itself is in
[page-components.md](page-components.md#adding-a-page-object).

## Summary

| Advantage | In one line |
|---|---|
| One object per page | every step class gets the same page object in a scenario |
| Right window | the page object searches the window it was built on |
| No `new` in steps | how page objects are built is written once, in `PageComponentFactory` |
| Created only when used | pages a scenario never uses are never built |
| Safe in parallel | each scenario has its own page objects |
| Nothing to clean up | page objects end with their scenario |
| Easy to find | `pages.` lists every page |
| Components | a part of a page comes from its page (`component(...)`), never from `Pages` |
