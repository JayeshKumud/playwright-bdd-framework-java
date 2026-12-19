package com.agenticqa.pages;

import com.agenticqa.core.TestSession;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.femodule.LoginPage;
import com.agenticqa.pages.femodule.PricePage;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.Page;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * Window pages come from Pages; a component (a part of a page in its own class) gets the window of the page or
 * component that creates it, however deep, and the factory refuses to keep one.
 */
public class ComponentsTest {

    private static final String HOME = """
            <title>Home</title>
            <button id="report" onclick="const w = window.open('about:blank', 'report');
                w.document.write('<title>Report</title><p>Report</p>'); w.document.close();">Report</button>
            """;

    /** A component, like a graph on a page. */
    public static class Graph implements PageComponent {
        private final Page plainPage;
        private final Healer healer;

        public Graph(Page page, Healer healer) {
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

        /** A component of this component. */
        public TimeRange timeRange() {
            return component(TimeRange.class);
        }
    }

    /** A component inside {@link Graph}. */
    public static class TimeRange implements PageComponent {
        private final Page plainPage;
        private final Healer healer;

        public TimeRange(Page page, Healer healer) {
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
    }

    private TestSession session;
    private Pages pages;
    private WindowNavigator windows;
    private Page first;

    @BeforeMethod
    public void openHome() {
        session = new TestSession();
        pages = new Pages(session);
        windows = new WindowNavigator(session, pages);
        first = session.page();
        first.setContent(HOME);
    }

    @AfterMethod(alwaysRun = true)
    public void closeSession() {
        session.close(false);
    }

    @Test
    public void aComponentAndItsOwnComponentsUseTheWindowOfThePageThatCreatesThem() {
        Page report = windows.open(() -> first.click("#report"), "Report");
        PageComponent reportPage = windows.current();

        Graph graph = reportPage.component(Graph.class);
        assertSame(graph.window(), report);
        assertSame(graph.healer(), reportPage.healer());
        assertSame(graph.timeRange().window(), report);   // a component of a component: the same window

        assertSame(pages.home().component(Graph.class).window(), first);   // the same class on another window
    }

    @Test
    public void onCurrentWindowUsesTheWindowTheScenarioIsOn() {
        assertSame(pages.onCurrentWindow(Graph.class).window(), first);
        Page report = windows.open(() -> first.click("#report"), "Report");
        assertSame(pages.onCurrentWindow(Graph.class).window(), report);
        windows.switchTo("Home");
        assertSame(pages.onCurrentWindow(Graph.class).window(), first);
    }

    @Test
    public void pagesKeepWindowPagesButRefuseComponents() {
        assertSame(pages.home(), pages.get(HomePage.class));
        assertSame(pages.login(), pages.get(LoginPage.class));
        assertTrue(PageComponentFactory.isWindowPage(HomePage.class));    // first window
        assertTrue(PageComponentFactory.isWindowPage(LoginPage.class));   // first window
        assertTrue(PageComponentFactory.isWindowPage(PricePage.class));   // the Window enum
        assertFalse(PageComponentFactory.isWindowPage(Graph.class));

        IllegalArgumentException refused = expectThrows(IllegalArgumentException.class, () -> pages.get(Graph.class));
        assertTrue(refused.getMessage().contains("component(Graph.class)"), refused.getMessage());
        assertTrue(refused.getMessage().contains("pages.onCurrentWindow(Graph.class)"), refused.getMessage());
        assertTrue(refused.getMessage().contains("FIRST_WINDOW_PAGES"), refused.getMessage());
        expectThrows(IllegalArgumentException.class, () -> PageComponentFactory.get(Graph.class, session));
    }
}
