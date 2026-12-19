package com.agenticqa.pages.instlogger;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.library.ui.UiAssertions;
import com.agenticqa.pages.PageComponent;
import com.agenticqa.pages.window.Window;
import com.microsoft.playwright.Page;

/**
 * The Inst Logger window, a window page: open it with {@code windows.switchToWindow(Window.INST_LOGGER)}, then use
 * {@code pages.instLogger()}. Its parts are components on this window: {@link #editor()}.
 */
public class TestInstLoggerPage implements PageComponent {

    /** The window's title, which is also its dropdown option. */
    public static final String PAGE_TITLE = Window.INST_LOGGER.text();

    /** The window; its locators heal. */
    private final Page page;

    /** The same window; its locators never heal. */
    private final Page plainPage;

    private final Healer healer;

    /** Wraps the window the Inst Logger page is shown in. */
    public TestInstLoggerPage(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.plainPage = HealingPage.plain(page);
        this.healer = healer;
    }

    @Override
    public Page window() {
        return plainPage;
    }

    @Override
    public Healer healer() {
        return healer;
    }

    /** Waits until the Inst Logger window is shown (its title) and ready. */
    @Override
    public TestInstLoggerPage verifyDisplayed() {
        UiAssertions.assertTitle(page, PAGE_TITLE);
        shared().pageLoad().waitUntilReady();
        return this;
    }

    /** The editor part of this window. */
    public TestEditor editor() {
        return component(TestEditor.class);
    }
}
