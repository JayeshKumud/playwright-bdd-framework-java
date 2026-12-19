package com.agenticqa.pages.instlogger;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.PageComponent;
import com.microsoft.playwright.Page;

import java.util.Map;

/**
 * The editor of the Inst Logger window, a component: {@code pages.instLogger().editor()}. It has two components of
 * its own, {@link #graph()} and {@link #rightPanel()}, on the same window.
 */
public class TestEditor implements PageComponent {

    /** The data of the second chart's line, read from the chart's React props. */
    static final String LINE_CHART_SCRIPT = "document.getElementsByClassName(\"VictoryContainer\")[1]"
            + ".getElementsByTagName('svg')[0][Object.keys(document.getElementsByClassName(\"VictoryContainer\")[0])"
            + ".find( k => k.startsWith('__reactFiber$'))].child.memoizedProps[3].props.data";

    /** The window; its locators heal. */
    private final Page page;

    /** The same window; its locators never heal. */
    private final Page plainPage;

    private final Healer healer;

    /** The window and healer of the page that shows the editor. */
    public TestEditor(Page page, Healer healer) {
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

    /** The graph of the editor. */
    public TestGMComponent graph() {
        return component(TestGMComponent.class);
    }

    /** The panel on the right of the editor. */
    public TestRightPanel rightPanel() {
        return component(TestRightPanel.class);
    }

    /** Each point of the line chart: its time (HH:mm) and value. */
    public Map<String, Double> lineChartData() {
        return graph().getGMDataByJavascriptWithTimeFormat(LINE_CHART_SCRIPT);
    }
}
