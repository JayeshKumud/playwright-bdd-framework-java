package com.agenticqa.pages.window;

import com.agenticqa.library.ui.UiAssertions;
import com.agenticqa.pages.GenericPage;
import com.agenticqa.pages.components.shared.PageLoad;
import lombok.extern.slf4j.Slf4j;
import com.agenticqa.pages.PageComponent;
import com.agenticqa.pages.PageComponentFactory;
import com.agenticqa.pages.Pages;
import com.agenticqa.pages.femodule.PricePage;
import com.agenticqa.library.ui.browser.BrowserWindow;
import com.agenticqa.config.Config;
import com.agenticqa.core.BrowserPool;
import com.agenticqa.core.TestSession;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moves a scenario between windows; {@link #current()} is the window steps, grid steps and screenshots use.
 * One per scenario (Pico), so no ThreadLocal. Which method to use (more in docs/windows.md):
 * <ul>
 * <li>{@link #current()}: which window am I on</li>
 * <li>{@link #switchToWindow(Window)}: go to an app window by name, opening it if needed</li>
 * <li>{@link #open(Runnable, String)}: open a window with your own action and go to it</li>
 * <li>{@link #switchTo(String)}: go to a window that is already open, by title</li>
 * <li>{@link #window(String)}: find an open window by title, without going to it</li>
 * <li>{@link #makeCurrent(PageComponent)}: make this page object's window current, no checks</li>
 * <li>{@link #makeCurrent(Page, Class)}: a page object of your class on a window you have, made current</li>
 * <li>{@link #isOpen(Window)}, {@link #isLoaded(Window)}: is a window open (and loaded) right now</li>
 * <li>{@link #closeWindow(Window)}, {@link #closeWindow(String)}, {@link #closeWindow()}: close a window</li>
 * </ul>
 */
@Slf4j
public class WindowNavigator {

    private final TestSession session;
    private final Pages pages;
    /** Page objects of the app's windows opened in this scenario. */
    private final Map<Window, PageComponent> opened = new EnumMap<>(Window.class);
    /** Windows opened in this scenario, by title. */
    private final Map<String, Page> windows = new LinkedHashMap<>();
    /** The window steps are on; null means the home page. */
    private PageComponent current;

    /** Pico injects the session and page objects; the navigator registers itself for {@code takeScreenshot()}. */
    public WindowNavigator(TestSession session, Pages pages) {
        this.session = session;
        this.pages = pages;
        session.keep(WindowNavigator.class, this);   // so static code (PageComponentFactory.takeScreenshot) finds it
    }

    /**
     * The page object of the last window opened or switched to, else the home page (also when that window has been
     * closed since). Never opens or switches.
     */
    public PageComponent current() {
        if (current != null && current.window().isClosed()) {
            log.info("The current window was closed; the home page is current again");
            current = null;
        }
        return current != null ? current : pages.home();
    }

    /**
     * Goes to an app window, then checks its title and page object, and returns that page object, now current. A window
     * already open with the window's title (opened by the navigator or any other code) is reused; otherwise it is
     * opened from the current window's dropdown.
     */
    public <T extends PageComponent> T switchToWindow(Window window) {
        if (window == Window.HOME) return makeCurrent(pages.home());
        PageComponent target = opened.get(window);
        if (target == null || target.window().isClosed()) {
            opened.remove(window);
            Page alreadyOpen = openWindowTitled(window.text());
            if (alreadyOpen != null) {
                log.info("'{}' is already open: going to it instead of opening it again", window);
                windows.put(window.text(), alreadyOpen);
                target = pageObjectOf(alreadyOpen);
                target.verifyDisplayed();
                return makeCurrent(target);
            }
            PageComponent from = current();
            Page shown = openWindow(() -> from.shared().dropdowns().select(window.text()), window.text(), from::verifyDisplayed);
            fitToConfig(shown);
            target = keep(window.page(), PageComponentFactory.create(window.page(), shown, from.healer()));
            target.verifyDisplayed();   // the window's own check, for example PricePage: Search Data button
            opened.put(window, target);
        }
        return makeCurrent(target);
    }

    /**
     * Runs an action that opens a window (new tab, reused, or same tab), waits for it, checks its title and makes
     * it current. {@code title} null accepts any new tab.
     */
    public Page open(Runnable openAction, String title) {
        return open(openAction, title, null);
    }

    /** {@link #open(Runnable, String)}, after checking the current window is ready ({@code ready}, may be null). */
    public Page open(Runnable openAction, String title, Runnable ready) {
        Page window = openWindow(openAction, title, ready);
        makeCurrent(pageObjectOf(window));
        return window;
    }

    /** Goes to an open window by title, with its page object; never opens one. */
    public Page switchTo(String title) {
        Page window = window(title);
        makeCurrent(pageObjectOf(window));
        return window;
    }

    /** Closes an app window, see {@link #closeWindow(String)}: {@code windows.closeWindow(Window.PRICE_BOOKING)}. */
    public <T extends PageComponent> T closeWindow(Window window) {
        return closeWindow(window.text());
    }

    /** Closes the current window, see {@link #closeWindow(String)}. */
    public <T extends PageComponent> T closeWindow() {
        return close(current().window());
    }

    /**
     * Closes an open window by title and returns the page object that is current now: the home page if the scenario
     * was on the closed window, else the one it was on. Fails if no such window is open, and for the home page, which
     * the scenario needs. Data not saved in the window is lost without a question.
     */
    public <T extends PageComponent> T closeWindow(String title) {
        boolean home = Window.HOME.text().equals(title);   // its title may be another, see HomePage.PAGE_TITLE
        return close(home ? session.page() : window(title));
    }

    /** Closes a window, forgets it and goes to the window that is current now. */
    private <T extends PageComponent> T close(Page window) {
        String title = titleOf(window);
        if (window == session.page()) {
            throw new AssertionError("The window '" + title + "' is the scenario's first window and cannot be closed");
        }
        window.close();
        log.info("Closed the window '{}'", title);
        opened.values().removeIf(page -> page.window() == window);
        windows.values().removeIf(page -> page == window);
        session.useGrid(window, null);   // a grid picked in it is gone
        return makeCurrent(current());
    }

    /** Finds an open window by title without going to it; fails if none has that title. */
    public Page window(String title) {
        Page known = windows.get(title);
        if (known != null && !known.isClosed()) return known;
        for (Page page : session.page().context().pages()) {
            if (title.equals(titleOf(page))) return page;
        }
        throw new AssertionError("No open window has the title '" + title + "'. Open windows: "
                + session.page().context().pages().stream().map(WindowNavigator::titleOf).toList());
    }

    /**
     * Whether a window with this title is open right now ("Home": the first window). Only looks: never waits, fails,
     * opens or switches.
     */
    public boolean isOpen(String title) {
        return openOrNull(title) != null;
    }

    /** {@link #isOpen(String)} for an app window: {@code windows.isOpen(Window.PRICE_BOOKING)}. */
    public boolean isOpen(Window window) {
        return isOpen(window.text());
    }

    /**
     * Whether a window with this title is open and has finished loading right now ({@link PageLoad#isReady()}). Only
     * looks, like {@link #isOpen(String)}.
     */
    public boolean isLoaded(String title) {
        Page window = openOrNull(title);
        return window != null && new PageLoad(window).isReady();
    }

    /** {@link #isLoaded(String)} for an app window: {@code windows.isLoaded(Window.PRICE_BOOKING)}. */
    public boolean isLoaded(Window window) {
        return isLoaded(window.text());
    }

    /** The open window with this title, the first window for "Home" (its title may be another), or null. */
    private Page openOrNull(String title) {
        if (!Window.HOME.text().equals(title)) return openWindowTitled(title);
        return session.page().isClosed() ? null : session.page();
    }

    /** An open window showing this title, or null. */
    private Page openWindowTitled(String title) {
        Page known = windows.get(title);
        if (known != null && !known.isClosed() && title.equals(titleOf(known))) return known;
        for (Page page : session.page().context().pages()) {
            if (!page.isClosed() && title.equals(titleOf(page))) return page;
        }
        return null;
    }

    /**
     * Gives a newly opened window the size from the config, like the first window: the page is
     * ui.viewport.width x ui.viewport.height, or, with ui.maximize on a headed run, the window is maximized and the
     * page fills it.
     */
    static void fitToConfig(Page window) {
        if (BrowserPool.maximized()) {
            BrowserWindow.maximize(window);
            BrowserWindow.resize(window);
        } else {
            window.setViewportSize(Config.getViewportWidth(), Config.getViewportHeight());
        }
    }

    /**
     * Makes this page object's window current, with no checks: {@code windows.makeCurrent(pages.customers().open())}.
     * The page of a window is also kept for the scenario, so {@code pages.price()} is the PricePage made current last,
     * whether its window came from the dropdown or from a click. A component is not kept.
     */
    @SuppressWarnings("unchecked")
    public <T extends PageComponent> T makeCurrent(PageComponent page) {
        page.window().bringToFront();
        if (PageComponentFactory.isWindowPage(page.getClass())) keep(page.getClass(), page);
        current = page;
        log.info("Now on the window '{}'", titleOf(page.window()));
        return (T) page;
    }

    /**
     * Brings a window to the front, creates a page object of {@code type} on it and makes it current, for a window
     * opened by any code, whatever its title: {@code windows.makeCurrent(opened, UnitViewPage.class)}. A new page
     * object each call.
     */
    public <T extends PageComponent> T makeCurrent(Page window, Class<T> type) {
        if (window == null || window.isClosed()) {
            throw new IllegalArgumentException("Cannot make " + type.getSimpleName() + " current: its window is "
                    + (window == null ? "null" : "closed"));
        }
        return makeCurrent(PageComponentFactory.create(type, window, session.healer()));
    }

    /** Stores the page object of an opened window in the session, so pages.get(type) returns it. */
    private <T extends PageComponent> T keep(Class<T> type, PageComponent page) {
        return session.putPageComponent(type, type.cast(page));
    }

    /**
     * Opens a window and waits for it without going to it: a new tab, a reused window or the same tab with a new page
     * (then the old page object is forgotten). Checks its title and waits until it is ready.
     */
    private Page openWindow(Runnable openAction, String title, Runnable ready) {
        if (ready != null) ready.run();
        Page source = current().window();
        BrowserContext context = source.context();
        Set<Page> before = Collections.newSetFromMap(new IdentityHashMap<>());
        before.addAll(context.pages());
        String sourceTitle = titleOf(source);

        openAction.run();
        Page window = findOpened(source, sourceTitle, before, title);

        window.waitForLoadState();
        if (window == source) session.useGrid(window, null);   // replaced in place: a grid picked for the old page is gone
        // a page object here shows an old page now: switching back opens it again
        opened.values().removeIf(old -> old.window() == window);
        if (title != null) {
            UiAssertions.assertTitle(window, title);
            windows.entrySet().removeIf(e -> e.getValue() == window && !e.getKey().equals(title));
            windows.put(title, window);
        }
        new PageLoad(window).waitUntilReady();
        return window;
    }

    /**
     * The window the action opened: a new tab, else a reused one with {@code title}, else {@code source} once it shows it.
     */
    private static Page findOpened(Page source, String sourceTitle, Set<Page> before, String title) {
        BrowserContext context = source.context();
        long end = System.currentTimeMillis() + Config.getNavigationMs();
        while (true) {
            for (Page page : context.pages()) {
                if (!before.contains(page)) {
                    log.info("'{}' opened a new window from '{}'", title == null ? page.url() : title, sourceTitle);
                    return page;
                }
            }
            if (title != null) {
                for (Page page : context.pages()) {
                    if (page != source && !page.isClosed() && title.equals(titleOf(page))) {
                        log.info("'{}' is an already open window (reused), not a new one", title);
                        return page;
                    }
                }
                if (!source.isClosed() && title.equals(titleOf(source))) {
                    log.info("'{}' replaced '{}' in the same window", title, sourceTitle);
                    return source;
                }
            }
            if (System.currentTimeMillis() >= end) {
                List<String> open = context.pages().stream().map(WindowNavigator::titleOf).toList();
                throw new AssertionError("Opened '" + (title == null ? "a window" : title) + "' from '" + sourceTitle
                        + "', but within " + Config.getNavigationMs() + " ms no new window opened"
                        + (title == null ? "" : " and no open window has the title '" + title + "'")
                        + ". Open windows: " + open);
            }
            if (!source.isClosed()) source.waitForTimeout(250);   // lets Playwright process the browser's events
            else context.pages().stream().filter(p -> !p.isClosed()).findFirst().ifPresent(p -> p.waitForTimeout(250));
        }
    }

    /** The page object of a window: the known one, its app window's, the home page, else a GenericPage. */
    private PageComponent pageObjectOf(Page window) {
        for (PageComponent page : opened.values()) {
            if (page.window() == window) return page;
        }
        String shownTitle = titleOf(window);
        for (Window app : Window.values()) {
            if (app == Window.HOME || !app.text().equals(shownTitle)) continue;
            PageComponent known = session.knownPageComponent(app.page());
            PageComponent page = known != null && known.window() == window
                    ? known   // already kept for this window
                    : keep(app.page(), PageComponentFactory.create(app.page(), window, session.healer()));
            opened.put(app, page);
            log.info("Found the window '{}', opened without the navigator", app);
            return page;
        }
        if (window == session.page()) return pages.home();
        return PageComponentFactory.create(GenericPage.class, window, session.healer());
    }

    /** The page's title, or "" while it is loading or closing. */
    private static String titleOf(Page page) {
        try {
            return page.isClosed() ? "" : page.title();
        } catch (PlaywrightException loadingOrClosed) {
            return "";
        }
    }
}
