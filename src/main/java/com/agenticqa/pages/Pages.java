package com.agenticqa.pages;

import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.femodule.LoginPage;
import com.agenticqa.pages.femodule.PricePage;
import com.agenticqa.pages.femodule.RolePage;
import com.agenticqa.pages.femodule.UniquePage;
import com.agenticqa.pages.instlogger.TestEditor;
import com.agenticqa.pages.instlogger.TestInstLoggerPage;
import com.agenticqa.pages.sample.CustomersPage;
import com.agenticqa.pages.window.WindowNavigator;
import com.agenticqa.core.TestSession;
import com.microsoft.playwright.Page;

/**
 * The scenario's page objects, injected into step classes: {@code pages.customers().open()}. They are kept in the
 * session, so they equal PageComponentFactory's; add a page with a method calling {@link #get}.
 */
public class Pages {

    private final TestSession session;

    /** Pico injects the scenario's session. */
    public Pages(TestSession session) {
        this.session = session;
    }

    /** @return the home page of this scenario */
    public HomePage home() {
        return get(HomePage.class);
    }

    /** @return the login page of this scenario (the first window) */
    public LoginPage login() {
        return get(LoginPage.class);
    }

    /** @return the role page of this scenario (the first window), where a role is picked after sign in */
    public RolePage role() {
        return get(RolePage.class);
    }

    /** @return the customers page of this scenario (the Customer window once WindowNavigator opened it) */
    public CustomersPage customers() {
        return get(CustomersPage.class);
    }

    /** The Price window; open it first with {@code windows.switchToWindow(Window.PRICE_BOOKING)}. */
    public PricePage price() {
        return get(PricePage.class);
    }

    /**
     * The Unique window; open it first with {@code windows.switchToWindow(Window.UNIQUE_WINDOW)} (it replaces Price Booking).
     */
    public UniquePage unique() {
        return get(UniquePage.class);
    }

    /** The Inst Logger window; open it first with {@code windows.switchToWindow(Window.INST_LOGGER)}. */
    public TestInstLoggerPage instLogger() {
        return get(TestInstLoggerPage.class);
    }

    /** The editor of the Inst Logger window (a component of it): {@code pages.testEditor().rightPanel()}. */
    public TestEditor testEditor() {
        return instLogger().editor();
    }

    /**
     * Any window page of this scenario (HomePage, LoginPage or a {@link com.agenticqa.pages.window.Window}'s page),
     * created on first use. A component fails: use {@link #onCurrentWindow(Class)} or its page's component(...).
     */
    public <T extends PageComponent> T get(Class<T> type) {
        return PageComponentFactory.get(type, session);
    }

    /**
     * A component on the window the scenario is on now (the one switchToWindow last went to, else the first window),
     * for a step used on several windows: {@code pages.onCurrentWindow(GMComponent.class)}.
     */
    public <T extends PageComponent> T onCurrentWindow(Class<T> type) {
        WindowNavigator windows = session.kept(WindowNavigator.class);
        Page window = windows != null ? windows.current().window() : session.page();
        return PageComponentFactory.create(type, window, session.healer());
    }
}
