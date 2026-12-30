# When a dropdown does not select

Checks to run, in order, when `shared().dropdowns().selectByTestId(...)` or `selectByLabel(...)` does not select a
value, for example in a window that an option or a button opened. Put them in the step, right before the select
that fails, run the scenario, and read the output. Remove them once the cause is found.

The examples use the field `data-testid="type-dropdown"` and the value `Value A`: put in your own.

## 1. Get the error

The message says which part failed:

```java
try {
    windows.current().shared().dropdowns().selectByTestId("type-dropdown", "Value A");
    System.out.println("selectByTestId finished without error");
} catch (Throwable e) {
    System.out.println("selectByTestId failed: " + e);
}
```

| Message | Means |
|---|---|
| finished without error, but the value did not change | the field showed that value already, so nothing was clicked |
| `the dropdown 'type-dropdown' has no value 'Value A'. It shows: [...]` | the list opened (or not) without that option; the list shows what it had. **Compare the two texts letter by letter first**: `Item a` is not `Item A` |
| `strict mode violation` | more than one field or input matches |
| an assertion on `hasValue` | the option was clicked, but the field shows another text afterwards |

## 2. The window

`shared()` searches the window of the page object it is called on, not the current window.

```java
PageComponent current = windows.current();
Page win = current.window();
System.out.println("current window: " + win.title() + " (" + current.getClass().getSimpleName() + ")");
System.out.println("all windows: " + win.context().pages().stream().map(Page::title).toList());
System.out.println("page object window: " + pages.onCurrentWindow(ItemsPage.class).window().title());
```

| Output | Fix |
|---|---|
| `current window` is the window it was opened from | the new window was not made current: open it with `windows.open(() -> ..., null)` or `selectUnitAndOpen(...)` |
| `page object window` is another window | the page object's constructor or `window()` uses another `Page`: `window()` must return the window it was created with |
| `GenericPage` | fine: the window has no page object in the `Window` enum |

`windows` is the `WindowNavigator` a step class gets in its constructor. Elsewhere:
`TestSession.current().kept(WindowNavigator.class)`.

## 3. The field

```java
System.out.println("data-testid: " + win.locator("[data-testid='type-dropdown']").count());
System.out.println("dropdowns:   " + win.locator(".dropdownV2-container, .menu-container, "
        + "[data-testid='hidden-select-container']").count());
System.out.println("frames:      " + win.frames().size());
```

| Output | Fix |
|---|---|
| `data-testid: 0` | the field has no such `data-testid` (maybe only an `id`): use `selectByLabel` with the label's whole text |
| `dropdowns: 0` and `frames` above 1 | the field is inside an iframe |
| `dropdowns: 0` and `frames: 1` | the window has not finished loading: call `verifyDisplayed()` first |

## 4. The list and the value

```java
Locator field = win.locator("[data-testid='type-dropdown']");
field.getByTestId("dropdown-v2-input").click();
win.waitForTimeout(1000);
System.out.println("field text: " + field.innerText());
System.out.println("options:    " + win.getByRole(AriaRole.OPTION).allInnerTexts());
System.out.println("matches:    " + field.getByText("Value A", new Locator.GetByTextOptions().setExact(true)).count());
String text = "Value A";
field.innerText().lines().forEach(line ->
        System.out.println("[" + line + "] equals: " + line.strip().equals(text)));
win.keyboard().press("Escape");
```

The value must be the option's whole text, as the list shows it: capitals, spaces and dashes count. The square
brackets show spaces at the ends.

| Output | Fix |
|---|---|
| `field text` and `options` show no list | the click does not open it (maybe only the arrow does) |
| `matches: 0`, no line `equals: true` | the text differs: copy it from the bracketed line |
| `matches: 1` | the value is right: go on with step 5 |

## 5. What the select does, one step at a time

```java
Locator field = win.locator("[data-testid='type-dropdown'] .dropdownV2-container, [data-testid='type-dropdown'].dropdownV2-container");
System.out.println("1 fields: " + field.count());
Locator input = field.getByTestId("dropdown-v2-input");
System.out.println("2 inputs: " + input.count() + ", value now: [" + input.inputValue() + "]");
System.out.println("3 already open: " + field.locator(".dropdownV2-input-container-open").count());
input.click();
Locator option = field.locator(":not(.dropdownV2-label)")
        .and(field.getByText("Value A", new Locator.GetByTextOptions().setExact(true)))
        .locator("visible=true");
System.out.println("4 options found: " + option.count());
option.first().click();
System.out.println("5 value after:  [" + input.inputValue() + "]");
```

| Output | Means |
|---|---|
| `2 ... value now` shows the value already | nothing to do: the select skips a field that shows it |
| `1` or `2` above 1 | more than one field or input matches |
| `4 options found: 0` | the option is not visible when it is looked for |
| `5 value after` differs from the value | the field shows the option in another way than the list, so the select's last check fails |

The code these steps copy is `selectIn` and `fieldOption` in
[Dropdowns](../src/main/java/com/agenticqa/pages/components/shared/Dropdowns.java). A project that copies the class
needs the same version of both.

## 6. It works in one environment and not in the other

Run this in **both** environments, right before the select that fails, and compare the output. It waits 10 seconds,
then looks in every window and every iframe. `page` is the `Page` of the class the code is in. Copy it exactly:
`count()` needs its brackets, and `data-testid` values are case-sensitive.

```java
String testId = "type-dropdown";
page.waitForTimeout(10000);
System.out.println("THIS CLASS USES: " + page.title() + " | " + page.url());
for (com.microsoft.playwright.Page p : page.context().pages()) {
    System.out.println("WINDOW: " + p.title() + " | " + p.url());
    for (com.microsoft.playwright.Frame f : p.frames()) {
        com.microsoft.playwright.Locator box = f.locator("[data-testid='" + testId + "']");
        System.out.println("  FRAME: " + f.url());
        System.out.println("    test id:   " + box.count());
        System.out.println("    dropdowns: " + f.locator(".dropdownV2-container").count());
        System.out.println("    menus:     " + f.locator(".menu-container").count());
        System.out.println("    selects:   " + f.locator("[data-testid='hidden-select-container']").count());
        System.out.println("    test ids:  " + f.locator("[data-testid]").evaluateAll(
                "list => list.map(e => e.getAttribute('data-testid')).join(', ')"));
        for (int i = 0; i < box.count(); i++) {
            System.out.println("    html " + i + ":    " + box.nth(i).evaluate("e => e.parentElement.outerHTML"));
        }
    }
}
page.screenshot(new com.microsoft.playwright.Page.ScreenshotOptions()
        .setPath(java.nio.file.Paths.get("target/dropdown.png")));
```

Then open `target/dropdown.png` and check whether the dropdown is on it.

| Output in the failing environment | Means | Fix |
|---|---|---|
| `test id: 1`, in the window this class uses | the page was only slow, or the field is built in another way | wait for the form before the select; if it still fails, compare the `html` lines of both environments |
| `test id: 1`, in another `WINDOW` | the page object uses the wrong window | see step 2 |
| `test id: 1`, under a second `FRAME` of the window | the dropdown is inside an iframe | the locator must go through `frameLocator(...)` |
| `test id: 0` everywhere, the dropdown is on the screenshot | the test id is different or missing there | take the right one from `test ids`, or use `selectByLabel` |
| `test id: 0` everywhere, no dropdown on the screenshot | the form did not open | check the step before it, and that environment's user and data |
