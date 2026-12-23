package com.agenticqa.pages;

import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.femodule.LoginPage;
import com.agenticqa.pages.components.shared.SharedComponents;
import com.agenticqa.pages.window.WindowNavigator;
import com.agenticqa.library.ui.aggrid.AgGrid;
import com.agenticqa.library.ui.browser.BrowserWindow;
import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * A page object: a public {@code (Page, Healer)} constructor, and its locators as fields on a self-healing page
 * ({@code this.page = HealingPage.of(page, healer, this)}). Actions common to every page are default methods here.
 */
public interface PageComponent {

    /** This page object's window, plain (its locators never heal), for anything the page object does not offer. */
    Page window();

    /** @return the scenario's healer this page object's locators use */
    Healer healer();

    /** @return the title of the browser page */
    default String getTitle() {
        return window().title();
    }

    /**
     * Maximizes this page's window, like its maximize button; follow with {@link #resize()} so the page fills it.
     * Headless runs have no real window, so nothing changes there. Chromium and Edge only.
     */
    default PageComponent maximize() {
        BrowserWindow.maximize(window());
        return this;
    }

    /** Makes this page fill its window, for example after {@link #maximize()}: {@code maximize().resize()}. */
    default PageComponent resize() {
        BrowserWindow.resize(window());
        return this;
    }

    /** Gives this page's window the size width x height and makes the page fill it; headless, the page gets that size. */
    default PageComponent resize(int width, int height) {
        BrowserWindow.resize(window(), width, height);
        return this;
    }

    /**
     * Waits until this page is shown and ready, else fails; page objects add their own checks and end with
     * {@code shared().pageLoad().waitUntilReady()}, which is all the default does.
     */
    default PageComponent verifyDisplayed() {
        shared().pageLoad().waitUntilReady();
        return this;
    }

    /**
     * A locator of this page object by its field or method name (for steps naming an element); fails listing the names.
     */
    default Locator locatorNamed(String name) {
        try {
            Method method = getClass().getMethod(name);
            if (Locator.class.isAssignableFrom(method.getReturnType())) return (Locator) method.invoke(this);
        } catch (NoSuchMethodException notAMethod) {
            // try a field
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(getClass().getSimpleName() + "." + name + "() failed: " + e.getCause(), e);
        }
        for (Class<?> type = getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                if (Locator.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    return (Locator) field.get(this);
                }
            } catch (NoSuchFieldException notHere) {
                // look in the superclass
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        List<String> names = new ArrayList<>();
        for (Method method : getClass().getMethods()) {
            if (method.getParameterCount() == 0 && Locator.class.isAssignableFrom(method.getReturnType())) {
                names.add(method.getName());
            }
        }
        throw new IllegalArgumentException(getClass().getSimpleName() + " has no locator '" + name
                + "': add a field public final Locator " + name + " (set in the constructor), or use one of: "
                + (names.isEmpty() ? "none" : String.join(", ", names)));
    }

    /**
     * The scenario's page objects, as steps get them: {@code pages().home()} is the same object as {@code pages.home()}.
     * Works only while a scenario runs. A page of another window ({@code pages().price()}) must be opened with
     * WindowNavigator first, else it is created on the first window.
     */
    default Pages pages() {
        return new Pages(TestSession.current());
    }

    /**
     * The scenario's window navigator, to open, switch or close windows from a page object:
     * {@code windows().makeCurrent(windows().open(openButton::click, "Window Title"), UnitViewPage.class)}.
     * Works only in a scenario whose step classes have a WindowNavigator injected (it is created there).
     */
    default WindowNavigator windows() {
        WindowNavigator windows = TestSession.current().kept(WindowNavigator.class);
        if (windows == null) {
            throw new IllegalStateException("No WindowNavigator in this scenario: a step class that has one injected"
                    + " creates it, so windows() works only in a scenario with window steps");
        }
        return windows;
    }

    /**
     * A part of this page in its own class, on this page's window with its healer: {@code component(GMComponent.class)}.
     * A component creates its own parts the same way, so all of them use the window of the page that opened it. A
     * new, light object each time (it holds only locators), so a component keeps no state between calls.
     */
    default <T extends PageComponent> T component(Class<T> type) {
        return PageComponentFactory.create(type, window(), healer());
    }

    /** The shared components (help, dropdown, filter dropdowns, buttons, loading) of this page's window. */
    default SharedComponents shared() {
        return new SharedComponents(window(), healer());
    }

    /**
     * The grid of this page's window: its only grid, or the one the scenario picked ("I use the grid with column ..."
     * or "... in ..."). With several grids and no pick, use {@link #agGrid(String)} or {@link #agGridIn(String)}.
     */
    default AgGrid agGrid() {
        String container = TestSession.chosenGridContainer(window());
        if (container != null) return agGridIn(container);
        String column = TestSession.chosenGridColumn(window());
        return column == null ? new AgGrid(window(), healer()) : agGrid(column);
    }

    /** The grid inside a locator of this page, by the locator's name: {@code pricePage.agGridIn("firstGrid")}. */
    default AgGrid agGridIn(String containerName) {
        return agGridIn(locatorNamed(containerName), containerName);
    }

    /** The grid inside an element of this page, never healed; {@code name} is used in messages. */
    default AgGrid agGridIn(Locator container, String name) {
        return new AgGrid(window(), healer(), HealingLocator.plain(container), name);
    }

    /** The grid of this window with a column with this header: {@code pricePage.agGrid("Header 1")}. */
    default AgGrid agGrid(String column) {
        return new AgGrid(window(), healer(), column);
    }
}
