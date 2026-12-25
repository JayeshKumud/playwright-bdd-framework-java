# Windows: which function to use

A scenario often has several browser windows (tabs) open: Home, Price Booking, Customer Window, a report popup.
[WindowNavigator](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), injected into step classes by
PicoContainer, knows which one the scenario is **on**: the **current window**. Every grid step, the screenshots and
`windows.current()` use that window.

| Function | In one line | Opens a window? | Changes the current window? | Returns |
|---|---|---|---|---|
| [current()](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Which window am I on** | no | no | the page object |
| [switchToWindow(Window.X)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Go to an app window by name, opening it if needed** | if it is not open | yes | the page object |
| [open(action, title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Open a window with your own action and go to it** | your action does | yes | the browser page |
| [switchTo(title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Go to a window that is already open, by title** | never | yes | the browser page |
| [window(title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Find an open window by title, without going to it** | never | no | the browser page |
| [makeCurrent(page)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Make this page object's window current**, no checks | never | yes | the page object |
| [isOpen(Window.X)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [isOpen(title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Is this window open right now**: never waits or fails | never | no | true or false |
| [isLoaded(Window.X)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [isLoaded(title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Is it open and finished loading right now**: never waits or fails | never | no | true or false |
| [closeWindow(Window.X)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [closeWindow(title)](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [closeWindow()](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java) | **Close a window**: an app window, one by title, or the current one | never | only if it was the closed one: then Home | the page object that is current now |

```
Is the window one of the app's (in Window.java)?
├── yes ─────────────────────────────────────────────► switchToWindow(Window.X)     (opens it if needed)
└── no
    ├── I open it myself (a click, a navigate) ─────► open(() -> ..., "Title")
    └── it is already open (the app opened it)
        ├── and I want to work in it ───────────────► switchTo("Title")
        └── I only want to look at it ──────────────► window("Title")
```

In a feature you need none of them: `When I open the Price Booking window` and `When I switch to the "Price
Booking" window` call `switchToWindow`. They are for your own steps and page objects.

`switchToWindow` first looks for a window already showing the window's title, whoever opened it (the navigator, your
own code, the app), and goes to it without clicking anything. Only when none is open does it open it from the current
window's dropdown. If the current window has been closed, `current()` is the home page again, so the dropdown is
never clicked on a closed page.

## Working with several windows: questions and answers

**In short:** open each window once through `windows`, then call `pages.xxx()` whenever you like. Every page object
remembers its own window, so its actions go there, whichever window is current or in front.

```java
windows.switchToWindow(Window.PRICE_BOOKING);      // window A: opened, registered and current
pages.price().openCustomerWindow();                // window B: your own method, opens it by a click (below)

pages.price().openFilter();                        // runs in window A
pages.customers().search("Item A");                // runs in window B
pages.price().openFilter();                        // window A again: no switching
```

### How do I open a window?

| The window opens | Use |
|---|---|
| from the dropdown | `windows.switchToWindow(Window.PRICE_BOOKING)` |
| by a click | `windows.open(...)`, see [the same page, opened from the dropdown or by a click](#the-same-page-opened-from-the-dropdown-or-by-a-click) |
| on its own, the app opened it | `windows.switchTo("Window Title")`, once it is open |

### When do I make a window current?

**Once, when it opens.** `switchToWindow`, `open` and `switchTo` do it for you. Only a window whose title is not exactly
the one in `Window` (a suffix, for example) needs `makeCurrent(opened, PricePage.class)` as well. This also registers the
page object, so `pages.price()` finds it from then on. The scenario's first window needs nothing.

**Again, only for what names no page:**

| You use | Which window | Make it current first? |
|---|---|---|
| `pages.price().openFilter()`, any method of a page object | that page's own | no |
| `PageComponentFactory.takeScreenshot(pages.price())` | that page's own | no |
| `windows.current()` | the current one | yes |
| `pages.onCurrentWindow(ChartComponent.class)` | the current one | yes |
| the shared grid steps in a feature | the current one | yes |
| `PageComponentFactory.takeScreenshot()` | the current one | yes |

To go back to a window that is open: `windows.makeCurrent(pages.price())`, whatever its title.

### When do I call `makeCurrent`, and when not?

Calling a page's method **uses** its window. `makeCurrent` **moves** the scenario to it, for the steps that come after.

| Situation | Call `makeCurrent`? |
|---|---|
| a click opened a window whose title has a suffix | **yes**, once: `windows.makeCurrent(opened, PricePage.class)` |
| the next step is a shared one (`onCurrentWindow`, `windows.current()`, a grid step) and the scenario is on another window | **yes**: `windows.makeCurrent(pages.price())` |
| you went to another window for a check, and shared steps go on with the first one | **yes**, back to the first one |
| you call a page's own method: `pages.price().openFilter()` | no |
| you just called `switchToWindow`, `switchTo` or `open` with the exact title | no, they did it |

In a step use the `windows` that is injected; in a page object, `windows()` is the same navigator.

```java
// a step followed by shared steps: from here the scenario is on Price Booking
PricePage price = windows.makeCurrent(pages.price());
price.openFilter();

// a shared step, for a component that several pages use: it runs on the window the scenario is on
pages.onCurrentWindow(ChartComponent.class).verifyDisplayed();

// a step for one page: it names the page, so the current window does not matter
pages.price().component(ChartComponent.class).verifyDisplayed();
```

A typical mistake: the scenario works on Price Booking, goes to Customer Window, and then runs the shared step for Price
Booking again. The current window is still Customer Window, so the shared step looks there and finds nothing. Go back
first: `When I switch to the "Price Booking" window`, or `makeCurrent` in the step before.

**Do not put `makeCurrent` in the getters of `Pages`** (`price()`, `customers()`). Any look at another page, even a short
check, would then move the scenario, and the next shared step would run on the wrong window. Keep the getters plain and
move in the step, where it can be seen.

### What if more windows are open?

- **Windows of different pages:** nothing to do. `pages.price()` and `pages.customers()` each use their own.
- **Two windows of the same page:** `pages.price()` is only the one made current **last**. Keep each page object in a
  variable to use both in one step:

```java
PricePage first = windows.makeCurrent(openedA, PricePage.class);
PricePage second = windows.makeCurrent(openedB, PricePage.class);
first.openFilter();      // window A
second.openFilter();     // window B
```

- **The current window was closed:** Home is current again. Do not use the closed window's page object: open the window
  again first.

### How do I reach a page's methods?

| Call | Use it |
|---|---|
| `pages.price().openFilter()` | **normally**, in any step |
| `windows.current().shared()...`, `windows.current().agGrid()...` | in a step that works on any window |
| `pages.onCurrentWindow(ChartComponent.class)` | for a part of a page shown in several windows |
| the page object that `switchToWindow` or `makeCurrent` returned | in the same step, or with two windows of one page |

`pages.price()` needs two things: `PricePage` in the `Window` enum (or in `FIRST_WINDOW_PAGES` for a page of the first
window), and a method in `Pages` that returns `get(PricePage.class)`.

### What not to do

| Do not | Why | Do instead |
|---|---|---|
| use `pages.price()` before its window is open | it is built on the **first** window and finds nothing | open the window first |
| `new PricePage(page, healer)` in a step | it is on the window you pass, often the wrong one, and is not registered | `pages.price()` |
| `makeCurrent(window(), PricePage.class)` in the page that opens it | `window()` is the window you are **leaving** | pass the `Page` that `open(...)` returned |
| click the button, then call `makeCurrent` with no `open(...)` | nothing waits for the new window | `windows.open(button::click, null)` |
| `open(action, "Price Booking")` or `switchTo("Price Booking")` when the title has a suffix | titles must match exactly | `open(action, null)`, then `makeCurrent` |
| `makeCurrent` before every action | not needed: page objects know their window | call the page's method |
| keep a page object in a step class field | it stays on the old window after the window is opened again | call `pages.price()` each time |

### It still does not find the element

Print these right before the line that fails:

```java
Page used = pages.price().window();
System.out.println("used by the page object: " + used.title());
System.out.println("all open windows: " + used.context().pages().stream().map(Page::title).toList());
System.out.println("found: " + used.locator("YOUR_SELECTOR").count() + ", frames: " + used.frames().size());
```

| Output | Cause |
|---|---|
| `used by the page object` is another window | the window was not registered: see "When do I make a window current?" |
| the right window, `found: 0`, `frames` above 1 | the element may be in an iframe: use `frameLocator(...)` |
| the right window, `found: 0`, `frames: 1` | the selector is wrong, or the page is still loading: call `verifyDisplayed()` first |
| the right window, `found: 1` | the locator in the page object differs from the selector you tried |

### `Target page, context or browser has been closed`

The window closed while Playwright was still working in it. The call log shows how far it got: only `waiting for
locator(...)` means the element had not been found yet. Print this right before the line that fails, and do not touch
the browser during the run:

```java
Page now = windows.current().window();
now.onClose(p -> System.out.println("CLOSED: the current window"));
now.onCrash(p -> System.out.println("CRASHED: the current window"));
now.context().browser().onDisconnected(b -> System.out.println("BROWSER CLOSED"));
now.context().pages().forEach(p -> System.out.println((p == now ? "CURRENT " : "other   ") + p.url()
        + " | found: " + p.locator("YOUR_SELECTOR").count()));
```

| Output | Cause |
|---|---|
| `CURRENT` finds 0, another window finds 1 | the scenario is on the wrong window: `switchToWindow` first |
| `CLOSED` only | the application or a step closed it: see [a click that closes the window](waits.md#a-click-that-closes-the-window) |
| `CRASHED` or `BROWSER CLOSED` | the browser crashed, or it was closed by hand or by the run being stopped |

## The same page, opened from the dropdown or by a click

Opening differs; using the page is the same, `pages.price()`.

| The window opens | Open it with |
|---|---|
| from the dropdown | `windows.switchToWindow(Window.PRICE_BOOKING)` |
| by a click, its title exactly the one in `Window` | `windows.open(button::click, "Price Booking")` |
| by a click, its title with a suffix or changing | `windows.open(button::click, null)`, then `makeCurrent(opened, PricePage.class)` |

```java
// a page object method that opens Price Booking for one item: "Price Booking - Item A"
public PricePage openPrice() {
    Page opened = windows().open(priceButton::click, null);      // null: any new window, whatever its title
    return windows().makeCurrent(opened, PricePage.class);
}

// a later step, whichever way the window was opened
pages.price().openFilter();
```

- `pages.price()` is the `PricePage` made current **last**, also after switching to another window.
- To go back to a window whose title has a suffix: `windows.makeCurrent(pages.price())`. `switchTo` needs the exact title.
- The page class must be in the `Window` enum, also if only a click opens it; otherwise `pages.get(...)` refuses it.
- `null` finds a **new** window only. For a page that replaces another in the same tab, give the exact title.
- `makeCurrent` checks nothing: call `verifyDisplayed()` to wait for the page. If that checks the exact title, it fails
  for a title with a suffix.

## `isOpen` and `isLoaded`

```java
if (windows.isOpen(Window.PRICE_BOOKING)) windows.closeWindow(Window.PRICE_BOOKING);
```

Open the file of: [isOpen](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [closeWindow](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [Window.PRICE_BOOKING](../src/main/java/com/agenticqa/pages/window/Window.java).

They answer for this moment only: right after a click that opens a window the answer can still be false.
`switchToWindow` and `open` wait for the window and for its loading, and fail if it does not come. In a feature,
`When I check whether the "Price Booking" window is open` writes both answers to the log and the Extent report and
never fails.

## `closeWindow`

```java
PricePage price = windows.switchToWindow(Window.PRICE_BOOKING);
// ... work in it ...
windows.closeWindow(Window.PRICE_BOOKING);        // Home is current again
```

Open the file of: [switchToWindow](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [closeWindow](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [the steps](../src/test/java/com/agenticqa/steps/common/WindowSteps.java).

In a feature: `When I close the "Price Booking" window` or `When I close the current window`. Closing the window the
scenario is on goes to Home, also when it was opened from another window: use `switchToWindow` to go back to that one.
Closing another window changes nothing else. The scenario's first window cannot be closed, and a window that is not open
fails with the list of open ones. Data not saved in the window is lost without a question. A window left open needs no
closing: all of them close when the scenario ends.

## `open(action, title)`

```java
Page report = windows.open(() -> pages.home().window().getByRole(AriaRole.LINK,
        new Page.GetByRoleOptions().setName("Report")).click(), "Report");
windows.current().agGrid().waitUntilLoaded();     // the Report window's grid
```

Open the file of: [windows.open](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [windows.current](../src/main/java/com/agenticqa/pages/window/WindowNavigator.java), [pages.home](../src/main/java/com/agenticqa/pages/Pages.java), [agGrid](../src/main/java/com/agenticqa/pages/PageComponent.java), [waitUntilLoaded](../src/main/java/com/agenticqa/library/ui/aggrid/AgGrid.java).

Runs the action, then finds the window it opened: a new tab, else an open window with that title (reused), else the
current tab once it shows that title (replaced in place). It checks the title, waits until the window is ready
(`shared().pageLoad().waitUntilReady()`) and makes it current. With `title` null any new tab is accepted. An overload
takes a third argument that checks the current window first: `open(action, "Report", () -> price.verifyDisplayed())`.

## Maximize and resize

Every page object has these, from `PageComponent`. Each works on that page's own window:

```java
pages.price().maximize().resize();      // maximize the window, then make the page fill it
pages.price().resize(1600, 900);        // a fixed window size; the page fills it
```

Inside a page, call them directly: `maximize(); resize();`.

- **Call `resize()` after `maximize()`.** The page has a fixed size (`ui.viewport.width` x `height`) and keeps it
  when only the window grows.
- **Headless runs have no real window.** `maximize()` changes nothing there; `resize(width, height)` gives the page
  that size.
- **Chromium and Edge only.** Other browsers log a note and go on.
- **New windows are already sized.** `switchToWindow` gives each new window the config size, maximized when
  `ui.maximize` is on in a headed run.

## Which page object a window gets

- a window of [Window.java](../src/main/java/com/agenticqa/pages/window/Window.java) (by title): its own page object, kept
  in the session, so `pages.price()` and `switchToWindow(Window.PRICE_BOOKING)` find it later;
- the scenario's first window: the home page;
- any other: a [GenericPage](../src/main/java/com/agenticqa/pages/GenericPage.java), which has what every page has
  (`agGrid()`, `shared()`, the dropdown, `verifyDisplayed()`).

## Tests

[WindowNavigatorTest](../src/test/java/com/agenticqa/pages/window/WindowNavigatorTest.java): popups, a reused window (also one
opened by other code after the current window closed), a page replaced in the same tab, closing windows, and the failure messages, on pages made with `setContent`.
