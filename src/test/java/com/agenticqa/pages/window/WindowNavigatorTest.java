package com.agenticqa.pages.window;

import com.agenticqa.pages.GenericPage;
import com.agenticqa.pages.PageComponentFactory;
import com.agenticqa.pages.Pages;
import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.femodule.PricePage;
import com.agenticqa.pages.femodule.UniquePage;
import com.agenticqa.config.Config;
import com.agenticqa.core.TestSession;
import com.agenticqa.pages.components.shared.Dropdowns;
import com.agenticqa.pages.components.shared.OptionUnit;
import com.microsoft.playwright.Page;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * {@link WindowNavigator#open}, {@link WindowNavigator#switchTo}, {@link WindowNavigator#window} and
 * {@link WindowNavigator#makeCurrent} on windows made with setContent: no application needed.
 */
public class WindowNavigatorTest {

    private static final String HOME = """
            <title>Home</title>
            <button id="report" onclick="const w = window.open('about:blank', 'report');
                w.document.write('<title>Report</title><p>Report</p>'); w.document.close();">Report</button>
            <button id="price" onclick="const w = window.open('about:blank');
                w.document.write('<title>Price Booking</title><p>Price</p>'); w.document.close();">Price</button>
            <button id="replace" onclick="document.title = 'Summary'; document.body.innerHTML = '<p>Summary</p>';">
                Summary</button>
            <button id="nothing">Nothing</button>
            <button id="row">Value A</button>
            <div id="menu" class="ag-menu" style="display:none">
              <div class="ag-menu-option" onclick="const w = window.open('about:blank');
                  w.document.write('<title>Details</title><p>Details</p>'); w.document.close();">View</div>
            </div>
            <script>
              document.getElementById('row').addEventListener('contextmenu', e => {
                e.preventDefault();
                document.getElementById('menu').style.display = 'block';
              });
            </script>
            """;

    private TestSession session;
    private WindowNavigator windows;
    private Page first;

    @BeforeMethod
    public void openHome() {
        session = new TestSession();
        windows = new WindowNavigator(session, new Pages(session));
        first = session.page();
        first.setContent(HOME);
    }

    @AfterMethod(alwaysRun = true)
    public void closeSession() {
        session.close(false);
    }

    @Test
    public void opensAWindowWithAnyActionAndGoesToIt() {
        assertTrue(windows.current() instanceof HomePage);
        Page report = windows.open(() -> first.click("#report"), "Report");
        assertEquals(report.title(), "Report");
        assertTrue(windows.current() instanceof GenericPage, windows.current().getClass().getName());
        assertSame(windows.current().window(), report);

        // looking at a window does not move the scenario
        assertSame(windows.window("Home"), first);
        assertSame(windows.current().window(), report);

        // by title, back and forth
        assertSame(windows.switchTo("Home"), first);
        assertTrue(windows.current() instanceof HomePage);
        windows.switchTo("Report");
        assertSame(windows.current().window(), report);
    }

    @Test
    public void aUnitOptionThatOpensAWindowMakesItCurrent() {
        session.bindToCurrentThread();
        Page details = new Dropdowns(first, session.healer()).selectUnitAndOpen("Value A", OptionUnit.VIEW, "Details");
        assertEquals(details.title(), "Details");
        assertSame(windows.current().window(), details);
    }

    @Test
    public void aNewWindowGetsTheViewportSizeFromTheConfig() {
        Page report = windows.open(() -> first.click("#report"), "Report");
        report.setViewportSize(800, 600);   // as if something else had changed it
        System.setProperty("ui.maximize", "false");   // dev.properties maximizes
        try {
            WindowNavigator.fitToConfig(report);
        } finally {
            System.clearProperty("ui.maximize");
        }
        assertEquals(report.viewportSize().width, Config.getViewportWidth());
        assertEquals(report.viewportSize().height, Config.getViewportHeight());
    }

    @Test
    public void anAppWindowOpenedByAnyActionGetsItsOwnPageObject() {
        Page price = windows.open(() -> first.click("#price"), "Price Booking");
        assertTrue(windows.current() instanceof PricePage, windows.current().getClass().getName());
        // remembered: switching to it by name does not open it again
        PricePage again = windows.switchToWindow(Window.PRICE_BOOKING);
        assertSame(again.window(), price);
        assertSame(new Pages(session).price(), again);
    }

    @Test
    public void switchToWindowReusesAnAlreadyOpenWindowEvenAfterTheCurrentOneClosed() {
        Page report = windows.open(() -> first.click("#report"), "Report");
        // opened by other code: the navigator was not told
        Page unique = first.waitForPopup(() -> first.click("#price"));
        unique.setContent("<title>Unique Window</title><p>Unique</p>");   // its check is the title: nothing recorded
        report.close();
        assertTrue(windows.current() instanceof HomePage, "the closed window is no longer current");

        UniquePage uniquePage = windows.switchToWindow(Window.UNIQUE_WINDOW);   // no dropdown on these pages
        assertSame(uniquePage.window(), unique);
        assertSame(windows.current(), uniquePage);
        assertEquals(first.context().pages().size(), 2, "no window opened");
    }

    @Test
    public void aPageReplacedInTheSameTabIsFoundByItsTitle() {
        Page summary = windows.open(() -> first.click("#replace"), "Summary");
        assertSame(summary, first);
        assertSame(windows.window("Summary"), first);
    }

    @Test
    public void takeScreenshotShowsTheWindowTheScenarioIsOn() {
        session.bindToCurrentThread();
        Page.ScreenshotOptions full = new Page.ScreenshotOptions().setFullPage(true);
        assertEquals(PageComponentFactory.takeScreenshot(), first.screenshot(full), "the home window, full page");
        assertEquals(PageComponentFactory.takeScreenshot(false), first.screenshot(), "the visible part");

        Page report = windows.open(() -> first.click("#report"), "Report");
        byte[] png = PageComponentFactory.takeScreenshot();
        assertEquals(png, report.screenshot(full), "the window opened last");
        assertEquals(java.util.Arrays.copyOf(png, 4), new byte[] {(byte) 0x89, 'P', 'N', 'G'});

        report.close();
        assertEquals(PageComponentFactory.takeScreenshot(), first.screenshot(full), "closed: the first window");
        assertEquals(PageComponentFactory.takeScreenshot(new Pages(session).home()), first.screenshot(full));
    }

    @Test
    public void takeScreenshotNeverOpensABrowser() {
        TestSession apiOnly = new TestSession();
        apiOnly.bindToCurrentThread();
        try {
            IllegalStateException e = expectThrows(IllegalStateException.class, PageComponentFactory::takeScreenshot);
            assertTrue(e.getMessage().contains("has not opened a browser page"), e.getMessage());
            assertTrue(!apiOnly.hasPage());
        } finally {
            apiOnly.close(false);
        }
    }

    @Test
    public void makeCurrentMovesTheScenarioWithoutChecks() {
        windows.open(() -> first.click("#report"), "Report");
        HomePage home = windows.makeCurrent(new Pages(session).home());
        assertSame(windows.current(), home);
    }

    /** The home page with the app's dropdown, whose option opens Price Booking, and a button that opens it for one item. */
    private static final String HOME_WITH_BOTH_WAYS = """
            <title>Open Platform</title>
            <button data-testid="dropdown-menu-button" onclick="document.getElementById('list').hidden = false">Menu</button>
            <ul id="list" aria-label="Dropdown Menu" hidden>
              <li role="option" onclick="show('Price Booking')"><span>Price Booking</span></li></ul>
            <button id="item" onclick="show('Price Booking - Item A')">Item A</button>
            <script>
              function show(title) {
                document.getElementById('list').hidden = true;
                const w = window.open('about:blank');
                w.document.write('<title>' + title + '</title><button type="button" data-testid="search"><div>Search Data</div></button>');
                w.document.close();
              }
            </script>
            """;

    @Test
    public void aPageOpenedFromTheDropdownOrByAClickIsTheOnePagesGives() {
        Pages pages = new Pages(session);
        first.setContent(HOME_WITH_BOTH_WAYS);

        PricePage fromDropdown = windows.switchToWindow(Window.PRICE_BOOKING);
        assertSame(pages.price(), fromDropdown);

        windows.switchToWindow(Window.HOME);
        Page opened = windows.open(() -> first.click("#item"), null);   // its title has a suffix
        PricePage fromClick = windows.makeCurrent(opened, PricePage.class);
        assertEquals(opened.title(), "Price Booking - Item A");
        assertSame(pages.price(), fromClick);
        assertSame(pages.price().window(), opened);

        windows.switchToWindow(Window.HOME);
        assertSame(pages.price(), fromClick, "still that window after leaving it");

        assertSame(windows.switchToWindow(Window.PRICE_BOOKING), fromDropdown);
        assertSame(pages.price(), fromDropdown, "the one made current last");
    }

    @Test
    public void aPageOpenedOnlyByAClickIsTheOnePagesGives() {
        Page opened = windows.open(() -> first.click("#report"), null);
        UniquePage unique = windows.makeCurrent(opened, UniquePage.class);
        assertSame(new Pages(session).unique(), unique);
        assertSame(windows.current(), unique);
    }

    @Test
    public void closingTheCurrentWindowGoesHomeAndItCanBeOpenedAgain() {
        Page price = windows.open(() -> first.click("#price"), "Price Booking");
        HomePage home = windows.closeWindow(Window.PRICE_BOOKING);
        assertTrue(price.isClosed());
        assertSame(home.window(), first);
        assertSame(windows.current(), home);

        Page again = windows.open(() -> first.click("#price"), "Price Booking");
        assertTrue(again != price, "a new window");
        assertSame(new Pages(session).price().window(), again);
        windows.closeWindow();
        assertTrue(again.isClosed());
        assertSame(windows.current().window(), first);
    }

    @Test
    public void closingAnotherWindowStaysOnTheCurrentOne() {
        Page report = windows.open(() -> first.click("#report"), "Report");
        Page price = windows.open(() -> first.click("#price"), "Price Booking");
        PricePage current = windows.closeWindow("Report");
        assertTrue(report.isClosed());
        assertSame(current.window(), price);
        assertSame(windows.current(), current);
    }

    @Test
    public void tellsWhetherAWindowIsOpenAndLoadedWithoutMovingOrFailing() {
        assertTrue(windows.isOpen(Window.HOME) && windows.isLoaded(Window.HOME));
        assertTrue(!windows.isOpen(Window.PRICE_BOOKING) && !windows.isLoaded(Window.PRICE_BOOKING), "not open yet");

        Page price = first.waitForPopup(() -> first.click("#price"));
        price.setContent("<title>Price Booking</title><p>Price</p><div class='spinner'>Loading</div>");
        assertTrue(windows.isOpen(Window.PRICE_BOOKING));
        assertTrue(!windows.isLoaded(Window.PRICE_BOOKING), "its loading indicator is visible");
        price.evaluate("document.querySelector('.spinner').remove()");
        assertTrue(windows.isLoaded("Price Booking"));
        assertSame(windows.current().window(), first, "the scenario did not move");

        price.close();
        assertTrue(!windows.isOpen("Price Booking") && !windows.isLoaded("Price Booking"), "closed");
    }

    @Test
    public void neverClosesTheFirstWindowOrOneThatIsNotOpen() {
        first.evaluate("document.title = 'Open Platform'");   // the app's home page is not titled Home
        AssertionError home = expectThrows(AssertionError.class, () -> windows.closeWindow(Window.HOME));
        assertEquals(home.getMessage(), "The window 'Open Platform' is the scenario's first window and cannot be closed");
        expectThrows(AssertionError.class, () -> windows.closeWindow());
        assertTrue(!first.isClosed());
        AssertionError missing = expectThrows(AssertionError.class, () -> windows.closeWindow(Window.PRICE_BOOKING));
        assertTrue(missing.getMessage().startsWith("No open window has the title 'Price Booking'"), missing.getMessage());
    }

    @Test
    public void failsClearlyWhenNoWindowHasTheTitle() {
        AssertionError missing = expectThrows(AssertionError.class, () -> windows.switchTo("Invoice"));
        assertTrue(missing.getMessage().startsWith("No open window has the title 'Invoice'. Open windows: [Home]"),
                missing.getMessage());
        AssertionError notOpened = expectThrows(AssertionError.class,
                () -> windows.open(() -> first.click("#nothing"), "Invoice"));
        assertTrue(notOpened.getMessage().startsWith("Opened 'Invoice' from 'Home', but within"), notOpened.getMessage());
        assertTrue(notOpened.getMessage().contains("no open window has the title 'Invoice'"), notOpened.getMessage());
    }
}
