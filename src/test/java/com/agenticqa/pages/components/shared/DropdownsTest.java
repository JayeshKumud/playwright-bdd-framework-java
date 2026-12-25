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
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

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

    /**
     * A field with 40 values in a list that scrolls. {@code LAZY} true: only the rows in view are on the page, the
     * others are drawn when the list is scrolled to them. {@code OUTSIDE} true: the list is not inside the field.
     */
    private static final String LONG_LIST = """
            <div data-testid="long"><div class="dropdownV2-container">
              <p class="dropdownV2-label">Header 4</p>
              <div class="dropdownV2-input-container"><input readonly data-testid="dropdown-v2-input" value=""></div>
              <div id="inside"></div></div></div>
            <div id="outside"></div>
            <script>
              const input = document.querySelector('input');
              const place = document.getElementById(OUTSIDE ? 'outside' : 'inside');
              input.onclick = () => {
                place.innerHTML = `<div id="scroller" style="height:120px;overflow-y:auto">
                  <ul style="position:relative;height:1200px;margin:0"></ul></div>`;
                const scroller = document.getElementById('scroller');
                const draw = () => {
                  const first = LAZY ? Math.floor(scroller.scrollTop / 30) : 0;
                  const last = LAZY ? Math.min(40, first + 5) : 40;
                  let rows = '';
                  for (let i = first; i < last; i++) rows += `<li role="option"
                      style="position:absolute;height:30px;top:${i * 30}px"><p style="margin:0">Item ${i + 1}</p></li>`;
                  scroller.firstElementChild.innerHTML = rows;
                };
                draw();
                scroller.scrollTop = window.openAt ?? 0;
                scroller.onscroll = () => setTimeout(draw, 50);
                scroller.onclick = e => { input.value = e.target.closest('li').innerText; place.innerHTML = ''; };
              };
            </script>""";

    @DataProvider
    public Object[][] longLists() {
        return new Object[][] {{false, false}, {true, false}, {true, true}};
    }

    @Test(dataProvider = "longLists")
    public void selectsTheLastValueOfALongList(boolean lazy, boolean outside) {
        openLongList(lazy, outside);
        dropdowns.selectByTestId("long", "Item 40");
        assertEquals(fieldValue("long"), "Item 40");
    }

    @Test
    public void selectsAValueAboveTheRowsALongListOpensAt() {
        openLongList(true, false);
        window.evaluate("window.openAt = 900");
        dropdowns.selectByTestId("long", "Item 10");
        assertEquals(fieldValue("long"), "Item 10");
    }

    @Test
    public void failsWhenALongListHasNoSuchValue() {
        openLongList(true, false);
        AssertionError missing = expectThrows(AssertionError.class, () -> dropdowns.selectByTestId("long", "Item 41"));
        assertTrue(missing.getMessage().contains("has no value 'Item 41'"), missing.getMessage());
    }

    private void openLongList(boolean lazy, boolean outside) {
        window.setContent(LONG_LIST.replace("LAZY", String.valueOf(lazy)).replace("OUTSIDE", String.valueOf(outside)));
    }

    /** A list that does not scroll, whose last item the mouse cannot reach. */
    private static final String LAST_UNREACHABLE = """
            <style>body { margin: 0; overflow: hidden; } p { margin: 0; } li { height: 30px; }
              #place { position: fixed; TOP; } ul { margin: 0; }
              #footer { position: fixed; bottom: 0; height: 40px; width: 100%; background: grey; z-index: 9; }</style>
            <div id="place"><div data-testid="last"><div class="dropdownV2-container">
              <div class="dropdownV2-input-container"><input readonly data-testid="dropdown-v2-input" value=""></div>
              <ul hidden>
                <li class="dropdownV2-list-item"><div><p class="dropdownV2-list-item-text">Value A</p></div></li>
                <li class="dropdownV2-list-item"><div><p class="dropdownV2-list-item-text">Value B</p></div></li>
              </ul></div></div></div>
            FOOTER
            <script>
              const list = document.querySelector('ul');
              const input = document.querySelector('input');
              input.onclick = () => { list.hidden = !list.hidden; };
              for (const item of list.querySelectorAll('li > div'))
                item.onclick = () => { input.value = item.innerText; list.hidden = true; };
            </script>""";

    @DataProvider
    public Object[][] unreachable() {
        return new Object[][] {{"top: 625px", "<div id='footer'>Footer</div>"}, {"top: 680px", ""}};
    }

    @Test(dataProvider = "unreachable")
    public void selectsTheLastValueUnderAFooterOrBelowTheWindow(String place, String footer) {
        window.setContent(LAST_UNREACHABLE.replace("TOP", place).replace("FOOTER", footer));
        dropdowns.selectByTestId("last", "Value A");
        assertEquals(fieldValue("last"), "Value A");
        dropdowns.selectByTestId("last", "Value B");
        assertEquals(fieldValue("last"), "Value B");
    }
}
