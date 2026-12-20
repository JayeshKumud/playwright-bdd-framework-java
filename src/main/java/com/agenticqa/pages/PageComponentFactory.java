package com.agenticqa.pages;

import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.femodule.LoginPage;
import com.agenticqa.pages.femodule.RolePage;
import com.agenticqa.pages.window.Window;
import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.Page;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Set;

/**
 * Creates each window page once per scenario, on first use: {@code PageComponentFactory.get(HomePage.class)}.
 * Pages live in the scenario's session, so parallel scenarios never share them. A component (a part of a page in its
 * own class) is never kept here: its page creates it on its own window with {@link PageComponent#component(Class)}.
 */
@Slf4j
public final class PageComponentFactory {

    /**
     * The pages shown in the scenario's first window, reached without switchToWindow (login, home). Add a page here
     * when the first window shows it; a page of another window goes in the {@link Window} enum instead.
     */
    public static final Set<Class<? extends PageComponent>> FIRST_WINDOW_PAGES =
            Set.of(LoginPage.class, RolePage.class, HomePage.class);

    private PageComponentFactory() {}

    /** The scenario's page object of a window page, created on first use; fails for a component. */
    public static <T extends PageComponent> T get(Class<T> pageToCreate) {
        return get(pageToCreate, TestSession.current());
    }

    /** Like {@link #get(Class)}, for a given session ({@link Pages} has it injected). */
    public static <T extends PageComponent> T get(Class<T> pageToCreate, TestSession session) {
        if (!isWindowPage(pageToCreate)) {
            String name = pageToCreate.getSimpleName();
            throw new IllegalArgumentException(name + " is a component, not the page of a window, so it has no window"
                    + " of its own: create it from the page that shows it with component(" + name + ".class), or in"
                    + " a step with pages.onCurrentWindow(" + name + ".class). Only the pages of"
                    + " PageComponentFactory.FIRST_WINDOW_PAGES and of the Window enum come from Pages: add " + name
                    + " to one of them if it is the page of a window.");
        }
        return session.pageComponent(pageToCreate, () -> create(pageToCreate, session.page(), session.healer()));
    }

    /**
     * True for the page of a window: a page of the first window ({@link #FIRST_WINDOW_PAGES}) or a {@link Window}'s
     * page. Everything else is a component.
     */
    public static boolean isWindowPage(Class<? extends PageComponent> type) {
        return FIRST_WINDOW_PAGES.contains(type)
                || Arrays.stream(Window.values()).anyMatch(window -> window.page() == type);
    }

    /**
     * A new page object on the given window with the healer, through its {@code (Page, Healer)} constructor: a
     * component of a page ({@link PageComponent#component(Class)}), or the page of a window WindowNavigator opened.
     */
    public static <T extends PageComponent> T create(Class<T> type, Page window, Healer healer) {
        try {
            return checked(type.getConstructor(Page.class, Healer.class).newInstance(window, healer));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(type.getSimpleName()
                    + " needs a public constructor (Page page, Healer healer)", e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("The constructor of " + type.getSimpleName() + " failed: "
                    + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create " + type.getSimpleName() + ": " + e, e);
        }
    }

    /**
     * Full-page PNG of the window the scenario is on ({@link WindowNavigator#current()}), or of the first window if
     * that one is closed. Fails if the scenario has not opened a browser page.
     */
    public static byte[] takeScreenshot() {
        return takeScreenshot(true);
    }

    /** Like {@link #takeScreenshot()}; {@code fullPage} false takes the visible part only. */
    public static byte[] takeScreenshot(boolean fullPage) {
        TestSession session = TestSession.current();
        if (!session.hasPage()) {
            throw new IllegalStateException("No screenshot: this scenario has not opened a browser page");
        }
        WindowNavigator windows = session.kept(WindowNavigator.class);
        Page window = windows != null ? windows.current().window() : session.page();
        if (window == null || window.isClosed()) {
            log.warn("The current window is closed: the screenshot shows the scenario's first window");
            window = session.page();
        }
        return screenshot(window, fullPage);
    }

    /** Full-page PNG of a page object's window: {@code takeScreenshot(pages.price())}. */
    public static byte[] takeScreenshot(PageComponent page) {
        return takeScreenshot(page, true);
    }

    /** PNG of a page object's window; {@code fullPage} false takes the visible part only. */
    public static byte[] takeScreenshot(PageComponent page, boolean fullPage) {
        Page window = page.window();
        if (window.isClosed()) {
            throw new IllegalStateException("No screenshot: the window of " + page.getClass().getSimpleName()
                    + " is closed");
        }
        return screenshot(window, fullPage);
    }

    private static byte[] screenshot(Page window, boolean fullPage) {
        byte[] png = window.screenshot(new Page.ScreenshotOptions().setFullPage(fullPage));
        log.info("Screenshot of '{}' ({}, {} bytes)", window.title(), fullPage ? "full page" : "visible part",
                png.length);
        return png;
    }

    /** Fails clearly if a new page object's {@code window()} or {@code healer()} returns null. */
    public static <T extends PageComponent> T checked(T page) {
        String name = page.getClass().getSimpleName();
        if (page.window() == null) {
            throw new IllegalStateException(name + ".window() returned null: keep the constructor's Page "
                    + "(this.plainPage = HealingPage.plain(page)) and return it from window()");
        }
        if (page.healer() == null) {
            throw new IllegalStateException(name + ".healer() returned null: keep the constructor's Healer and "
                    + "return it from healer()");
        }
        return page;
    }
}
