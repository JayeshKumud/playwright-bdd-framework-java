package com.agenticqa.pages;

import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ViewportSize;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;

/** The maximize and resize every page object gets from {@link PageComponent}, on a headless browser. */
public class WindowSizeTest {

    private Playwright playwright;
    private Browser browser;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    private PageComponent pageObject(Page window) {
        return new GenericPage(window, new Healer(FingerprintStore.separate(
                "target/healing/test-fingerprints-" + System.nanoTime() + ".json")));
    }

    @Test
    public void resizeGivesThePageThatSize() {
        Page window = browser.newPage(new Browser.NewPageOptions().setViewportSize(1280, 720));
        pageObject(window).resize(1600, 900);
        ViewportSize size = window.viewportSize();
        assertEquals(size.width + "x" + size.height, "1600x900");
        window.close();
    }

    @Test
    public void maximizeAndResizeChainOnTheSamePageObject() {
        Page window = browser.newPage(new Browser.NewPageOptions().setViewportSize(1280, 720));
        PageComponent page = pageObject(window);
        assertSame(page.maximize().resize(), page);
        window.close();
    }
}
