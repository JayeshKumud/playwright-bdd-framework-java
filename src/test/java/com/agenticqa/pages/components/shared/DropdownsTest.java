package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * {@link Dropdowns#select}: an option that is there, a list that closes too soon, an option that is not there; and the
 * dropdown fields, {@link Dropdowns#selectByTestId} and {@link Dropdowns#selectByLabel}.
 */
public class DropdownsTest {

    /**
     * A dropdown menu whose open list sits in a wrapper covering the page, like the app's: while it is open the menu
     * button cannot be clicked. {@code closeFirst} makes the list close right after its first opening.
     */
    private static final String MENU = """
            <title>Home</title>
            <style>.dropdown-menu-wrapper { position: fixed; inset: 0; }</style>
            <p id="picked"></p>
            <button data-testid="dropdown-menu-button" onclick="openMenu()">Menu</button>
            <div id="wrapper"></div>
            <script>
              let opened = 0;
              function openMenu() {
                opened++;
                document.getElementById('wrapper').innerHTML = `<div class="dropdown-menu-wrapper">
                  <ul aria-label="Dropdown Menu">
                    <li role="option" onclick="pick('Item A')"><span>Item A</span></li>
                    <li role="option" onclick="pick('Item B')"><span>Item B</span></li>
                  </ul></div>`;
                document.addEventListener('keydown', e => { if (e.key === 'Escape') closeMenu(); }, { once: true });
                if (window.closeFirst && opened === 1) closeMenu();
              }
              function closeMenu() { document.getElementById('wrapper').innerHTML = ''; }
              function pick(text) { document.getElementById('picked').textContent = text; closeMenu(); }
            </script>
            """;

    /**
     * Two dropdown fields (dropdownV2): "first" shows its list inside the field, "second" elsewhere on the page, as
     * options. A click on the input opens or closes the list; {@code window.clicks} counts those clicks.
     */
    private static final String FIELDS = """
            <div data-testid="first"><div class="dropdownV2-container">
              <p class="dropdownV2-label">Value A</p>
              <div class="dropdownV2-input-container"><input readonly data-testid="dropdown-v2-input" value="Value B">
              </div><div class="list"></div></div></div>
            <div data-testid="second"><div class="dropdownV2-container">
              <p class="dropdownV2-label">Header 2</p>
              <div class="dropdownV2-input-container"><input readonly data-testid="dropdown-v2-input" value="">
              </div></div></div>
            <div id="elsewhere"></div>
            <script>
              window.clicks = 0;
              const values = ['Value A', 'Value A (new)', 'Value B'];
              for (const field of document.querySelectorAll('.dropdownV2-container')) {
                const input = field.querySelector('input');
                const box = field.querySelector('.dropdownV2-input-container');
                const inside = field.querySelector('.list');
                const list = inside ?? document.getElementById('elsewhere');
                const close = () => { list.innerHTML = ''; box.classList.remove('dropdownV2-input-container-open'); };
                input.onclick = () => {
                  window.clicks++;
                  if (list.innerHTML) return close();
                  box.classList.add('dropdownV2-input-container-open');
                  list.innerHTML = values.map(v => inside ? `<div class="item"><span>${v}</span></div>`
                      : `<div role="option">${v}</div>`).join('');
                  for (const item of list.children) item.onclick = () => { input.value = item.innerText; close(); };
                };
                document.addEventListener('keydown', e => { if (e.key === 'Escape') close(); });
              }
            </script>
            """;

    private Playwright playwright;
    private Browser browser;
    private Page window;
    private Dropdowns dropdowns;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        window = browser.newPage();
        window.setContent(MENU);
        Healer healer = new Healer(FingerprintStore.separate(
                "target/healing/test-fingerprints-" + System.nanoTime() + ".json"));
        dropdowns = new Dropdowns(window, healer);
    }

    @AfterMethod(alwaysRun = true)
    public void closePage() {
        window.close();
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @Test
    public void selectsAnOption() {
        dropdowns.select("Item B");
        assertEquals(window.textContent("#picked"), "Item B");
    }

    @Test
    public void reopensTheMenuOnceWhenTheListClosedByItself() {
        window.evaluate("window.closeFirst = true");
        dropdowns.select("Item A");
        assertEquals(window.textContent("#picked"), "Item A");
        assertEquals(window.evaluate("opened"), 2);
    }

    @Test
    public void failsAtOnceWhenTheOptionIsNotThereAndClosesTheMenu() {
        long start = System.currentTimeMillis();
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.select("Item C"));
        assertEquals(missing.getMessage(), "The dropdown menu has no option 'Item C'. Options: [Item A, Item B]");
        assertTrue(System.currentTimeMillis() - start < 15_000, "no long retries");
        assertFalse(dropdowns.menuList().isVisible(), "the menu was closed");
        dropdowns.select("Item A");   // the menu button can be clicked again
        assertEquals(window.textContent("#picked"), "Item A");
    }

    @Test
    public void selectsAValueInADropdownFieldByTestIdOrLabel() {
        window.setContent(FIELDS);
        dropdowns.selectByTestId("first", "Value A").selectByTestId("second", "Value A (new)");
        assertEquals(fieldValue("first"), "Value A");
        assertEquals(fieldValue("second"), "Value A (new)");
        dropdowns.selectByLabel("Header 2", "Value B").selectByLabel("Value A", "Value A (new)");
        assertEquals(fieldValue("second"), "Value B");
        assertEquals(fieldValue("first"), "Value A (new)");
    }

    @Test
    public void clicksADropdownFieldOnlyWhenNeeded() {
        window.setContent(FIELDS);
        dropdowns.selectByTestId("first", "Value B");   // shown already
        assertEquals(window.evaluate("window.clicks"), 0);
        window.click("[data-testid='first'] input");    // open already
        dropdowns.selectByTestId("first", "Value A");
        assertEquals(window.evaluate("window.clicks"), 1);
    }

    @Test
    public void failsWhenADropdownFieldHasNoSuchValueAndClosesIt() {
        window.setContent(FIELDS);
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.selectByTestId("first", "Value"));
        assertEquals(missing.getMessage(), "the dropdown 'first' has no value 'Value'. It shows: [Value A, Value A,"
                + " Value A (new), Value B]");
        assertEquals(window.locator(".dropdownV2-input-container-open").count(), 0);
        assertEquals(fieldValue("first"), "Value B");
    }

    /**
     * Two button dropdowns (menu-container) in a dialog that Escape closes, their values as list items or as buttons.
     * A closed list stays in the page, hidden. {@code window.clicks} counts the clicks on their buttons.
     */
    private static final String BUTTON_DROPDOWNS = """
            <style>nav.inactive { display: none; }</style>
            <div id="dialog"><form onsubmit="return false">
              <div><label class="title" for="itemDropdown">Header 1 of the form</label>
                <div class="menu-container menu-container-closed" data-cy="menu-container"><p class="label">Header 1</p>
                  <button class="menu-trigger " data-testid="dropdown-btn"><span class="menu-trigger_title">Choose an option</span>
                    <span class="menu-trigger_icon"></span></button>
                  <nav class="menu inactive undefined" data-cy="item-list"><ul><li><span>Value A</span></li>
                    <li><span>Value A (new)</span></li><li><span>Value B</span></li></ul></nav></div></div>
              <div><div class="menu-container menu-container-closed" data-cy="menu-container"><p class="label">Header 2</p>
                  <button class="menu-trigger " data-testid="dropdown-btn"><span class="menu-trigger_title">Choose an option</span>
                    <span class="menu-trigger_icon"></span></button>
                  <nav class="menu inactive undefined" data-cy="item-list"><button>Value A</button>
                    <button>Value B</button></nav></div></div>
            </form></div>
            <script>
              window.clicks = 0;
              for (const menu of document.querySelectorAll('.menu-container')) {
                const nav = menu.querySelector('nav');
                const toggle = () => {
                  nav.classList.toggle('inactive');
                  menu.classList.toggle('menu-container-closed');
                };
                menu.querySelector('.menu-trigger').onclick = () => { window.clicks++; toggle(); };
                for (const item of nav.querySelectorAll('li, button')) {
                  item.onclick = () => {
                    menu.querySelector('.menu-trigger_title').textContent = item.textContent;
                    toggle();
                  };
                }
              }
              document.addEventListener('keydown', e => {
                if (e.key === 'Escape') document.getElementById('dialog').remove();
              });
            </script>
            """;

    @Test
    public void selectsAValueInAButtonDropdownByEitherLabel() {
        window.setContent(BUTTON_DROPDOWNS);
        dropdowns.selectByLabel("Header 1", "Value A").selectByLabel("Header 2", "Value B");
        assertEquals(buttonDropdownValues(), List.of("Value A", "Value B"));
        dropdowns.selectByLabel("Header 1 of the form", "Value A (new)");
        assertEquals(buttonDropdownValues(), List.of("Value A (new)", "Value B"));
    }

    @Test
    public void selectsAValueInAButtonDropdownByTestIdWhereverTheIdIs() {
        for (String on : List.of("div:has(> .menu-container)", ".menu-container", ".menu-trigger")) {
            window.setContent(BUTTON_DROPDOWNS);
            window.locator(on).first().evaluate("e => e.setAttribute('data-testid', 'type-dropdown')");
            dropdowns.selectByTestId("type-dropdown", "Value A");
            assertEquals(buttonDropdownValues(), List.of("Value A", "Choose an option"), on);
        }
    }

    @Test
    public void clicksAButtonDropdownOnlyWhenNeeded() {
        window.setContent(BUTTON_DROPDOWNS);
        window.locator(".menu-trigger").first().click();   // open already
        dropdowns.selectByLabel("Header 1", "Value A");
        dropdowns.selectByLabel("Header 1", "Value A");    // shown already
        assertEquals(window.evaluate("window.clicks"), 1);
    }

    @Test
    public void failsWhenAButtonDropdownHasNoSuchValueAndClosesOnlyItsList() {
        window.setContent(BUTTON_DROPDOWNS);
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.selectByLabel("Header 1", "Value"));
        assertEquals(missing.getMessage(), "the dropdown 'Header 1' has no value 'Value'. It shows: [Value A,"
                + " Value A (new), Value B]");
        assertEquals(window.locator("nav.inactive").count(), 2);
        assertEquals(buttonDropdownValues(), List.of("Choose an option", "Choose an option"));
    }

    /**
     * Two React Aria selects: a button, and a hidden native select that also holds the values. The open list is drawn
     * at the end of the page and the rest is aria-hidden meanwhile. {@code window.clicks} counts the button clicks.
     */
    private static final String ARIA_SELECTS = """
            <style>[data-testid='hidden-select-container'] { position: fixed; width: 1px; height: 1px; overflow: hidden; }
            </style>
            <div id="form">
              <div data-testid="first"><div class="select"><span>Header 1</span>
                <button type="button" aria-haspopup="listbox" aria-expanded="false"><span>Choose</span><i></i></button>
                <div aria-hidden="true" data-testid="hidden-select-container"><label>Header 1<select tabindex="-1">
                  <option></option><option>Value A</option><option>Value B</option></select></label></div></div></div>
              <label>Header 2</label><div class="select" data-testid="second">
                <button type="button" aria-haspopup="listbox" aria-expanded="false" data-testid="third"><span>Choose</span>
                </button><div aria-hidden="true" data-testid="hidden-select-container"><label><select tabindex="-1">
                  <option></option><option>Value A</option><option>Value B</option></select></label></div></div>
            </div>
            <div id="popover"></div>
            <script>
              window.clicks = 0;
              const form = document.getElementById('form');
              const popover = document.getElementById('popover');
              const close = () => {
                popover.innerHTML = '';
                form.removeAttribute('aria-hidden');
                document.querySelectorAll('button').forEach(b => b.setAttribute('aria-expanded', 'false'));
              };
              for (const button of document.querySelectorAll('button')) {
                button.onclick = () => {
                  window.clicks++;
                  button.setAttribute('aria-expanded', 'true');
                  form.setAttribute('aria-hidden', 'true');
                  popover.innerHTML = `<div role="listbox"><div role="option"><span>Value A</span></div>
                    <div role="option">Value A (new)</div><div role="option">Value B</div></div>`;
                  for (const option of popover.querySelectorAll('[role=option]')) option.onclick = () => {
                    button.querySelector('span').textContent = option.textContent;
                    close();
                  };
                };
              }
              document.addEventListener('keydown', e => { if (e.key === 'Escape') close(); });
            </script>
            """;

    @Test
    public void selectsAValueInAnAriaSelectByTestIdOrLabel() {
        window.setContent(ARIA_SELECTS);
        dropdowns.selectByTestId("first", "Value A").selectByTestId("second", "Value B");
        assertEquals(ariaSelectValues(), List.of("Value A", "Value B"));
        dropdowns.selectByTestId("third", "Value A (new)");
        assertEquals(ariaSelectValues(), List.of("Value A", "Value A (new)"));
        dropdowns.selectByLabel("Header 1", "Value B").selectByLabel("Header 2", "Value A");
        assertEquals(ariaSelectValues(), List.of("Value B", "Value A"));
    }

    @Test
    public void clicksAnAriaSelectOnlyWhenNeeded() {
        window.setContent(ARIA_SELECTS);
        window.locator("button").first().click();        // open already
        dropdowns.selectByTestId("first", "Value A");
        dropdowns.selectByTestId("first", "Value A");    // shown already
        assertEquals(window.evaluate("window.clicks"), 1);
    }

    @Test
    public void failsWhenAnAriaSelectHasNoSuchValueAndClosesItsList() {
        window.setContent(ARIA_SELECTS);
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.selectByTestId("first", "Value"));
        assertEquals(missing.getMessage(), "the dropdown 'first' has no value 'Value'. It shows: [Value A,"
                + " Value A (new), Value B]");
        assertEquals(window.locator("[role=listbox]").count(), 0);
        assertEquals(ariaSelectValues(), List.of("Choose", "Choose"));
    }

    private List<String> ariaSelectValues() {
        return window.locator("button[aria-haspopup] span").allTextContents();
    }

    private List<String> buttonDropdownValues() {
        return window.locator(".menu-trigger_title").allTextContents();
    }

    private String fieldValue(String testId) {
        return window.inputValue("[data-testid='" + testId + "'] input");
    }

    private static final String UNIT_LIST = """
            <div class="ag-row">
              <div class="ag-cell"><button>Value A</button></div>
              <div class="ag-cell"><button>Value B</button></div>
            </div>
            <div id="menu" class="ag-menu" style="display:none">
              <div class="ag-menu-option"><span class="ag-menu-option-text">Edit</span></div>
              <div class="ag-menu-option"><span class="ag-menu-option-text">Edit all</span></div>
              <div class="ag-menu-option"><span class="ag-menu-option-text">Delete</span></div>
            </div>
            <div id="picked"></div>
            <script>
              const menu = document.getElementById('menu');
              let target = '';
              document.querySelectorAll('button').forEach(b => b.addEventListener('contextmenu', e => {
                e.preventDefault();
                target = b.innerText;
                menu.style.display = 'block';
              }));
              document.querySelectorAll('.ag-menu-option').forEach(o => o.addEventListener('click', () => {
                document.getElementById('picked').innerText = target + ': ' + o.innerText.trim();
                menu.style.display = 'none';
              }));
              document.addEventListener('keydown', e => { if (e.key === 'Escape') menu.style.display = 'none'; });
            </script>""";

    @Test
    public void selectUnitPicksTheOptionWithExactlyThatText() {
        window.setContent(UNIT_LIST);
        dropdowns.selectUnit("Value B", OptionUnit.EDIT);
        assertEquals(window.innerText("#picked"), "Value B: Edit");
    }

    @Test
    public void selectUnitPicksTheOptionOfTheButtonRightClicked() {
        window.setContent(UNIT_LIST);
        dropdowns.selectUnit("Value A", OptionUnit.DELETE);
        assertEquals(window.innerText("#picked"), "Value A: Delete");
    }

    @Test
    public void selectUnitFindsAButtonWhoseIconAddsItsTitleToTheButtonsName() {
        String icon = "<button data-testid='unit'><div title='Status: unknown' style='width:9px;height:9px'></div><span>";
        window.setContent(UNIT_LIST.replace("<button>Value A</button>", icon + "Value B2</span></button>")
                .replace("<button>Value B</button>", icon + "Value B</span></button>"));
        dropdowns.selectUnit("Value B", OptionUnit.EDIT);
        assertEquals(window.innerText("#picked"), "Value B: Edit");
    }

    @Test
    public void selectUnitWorksOnAUnitMenuWhoseOptionsUnderlineALetter() {
        window.setContent(UNIT_LIST.replace("class=\"ag-menu\"", "role=\"listbox\" aria-label=\"Unit Menu\"")
                .replace("class=\"ag-menu-option\"", "role=\"option\"").replace("'.ag-menu-option'", "'[role=option]'")
                .replace(">Edit<", "><u>E</u>dit<"));
        dropdowns.selectUnit("Value B", OptionUnit.EDIT);
        assertEquals(window.innerText("#picked"), "Value B: Edit");
        AssertionError error = expectThrows(AssertionError.class, () -> dropdowns.selectUnit("Value A", OptionUnit.COPY));
        assertTrue(error.getMessage().contains("It shows: [Edit, Edit all, Delete]"), error.getMessage());
    }

    @Test
    public void selectUnitFailsAtOnceNamingTheOptionsAndClosesTheList() {
        window.setContent(UNIT_LIST);
        AssertionError error = expectThrows(AssertionError.class, () -> dropdowns.selectUnit("Value A", OptionUnit.COPY));
        assertTrue(error.getMessage().contains("the list has no option 'Copy'. It shows: [Edit, Edit all, Delete]"),
                error.getMessage());
        assertFalse(window.locator("#menu").isVisible());
    }

    private static final String LIST_ITEMS = """
            <div data-testid="items"><div class="dropdownV2-container">
              <p class="dropdownV2-label">Header 3</p>
              <div class="dropdownV2-input-container"><input readonly data-testid="dropdown-v2-input" value="Value A"></div>
              <ul class="list" hidden>
                <li data-testid="dropdown-v2-list-item-0"><p class="dropdownV2-list-item-text">Value A</p></li>
                <li data-testid="dropdown-v2-list-item-1"><p class="dropdownV2-list-item-text">Value B</p></li>
              </ul></div></div>
            <style>.dropdownV2-list-item-text { pointer-events: none; }</style>
            <script>
              const list = document.querySelector('.list');
              const input = document.querySelector('input');
              input.onclick = () => { list.hidden = !list.hidden; };
              for (const item of list.children) item.onclick = () => { input.value = item.innerText; list.hidden = true; };
            </script>""";

    @Test
    public void clicksTheListItemWhenItTakesTheClicksInsteadOfItsText() {
        window.setContent(LIST_ITEMS);
        dropdowns.selectByTestId("items", "Value B");
        assertEquals(window.locator("input").inputValue(), "Value B");
        assertFalse(window.locator(".list").isVisible());
    }
}
