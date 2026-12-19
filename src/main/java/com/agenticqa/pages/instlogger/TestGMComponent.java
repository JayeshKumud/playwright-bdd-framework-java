package com.agenticqa.pages.instlogger;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.PageComponent;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The graph of the editor, a component: {@code pages.instLogger().editor().graph()}. */
public class TestGMComponent implements PageComponent {

    /** How long to wait for the chart to be drawn and have data. */
    private static final int CHART_WAIT_MS = 30000;

    /** Checks each step of the chart script and says where it stops; used only in the error message. */
    private static final String CHART_CHECK = "() => {"
            + " const charts = document.getElementsByClassName('VictoryContainer');"
            + " const r = { '1 charts': charts.length };"
            + " if (charts.length < 2) return r;"
            + " const svg = charts[1].getElementsByTagName('svg')[0];"
            + " r['2 svg'] = !!svg; if (!svg) return r;"
            + " const key = Object.keys(charts[0]).find(k => k.startsWith('__reactFiber$'));"
            + " r['3 react keys'] = Object.keys(svg).filter(k => k.startsWith('__react')).join(' ');"
            + " const fiber = key && svg[key]; if (!fiber) return r;"
            + " r['4 child'] = !!fiber.child; if (!fiber.child) return r;"
            + " const props = fiber.child.memoizedProps;"
            + " r['5 children'] = Array.isArray(props)"
            + "   ? props.map((p, i) => i + ': ' + (p && p.props ? (p.props.data ? 'data(' + p.props.data.length + ')' : 'no data') : String(p))).join(', ')"
            + "   : 'not a list: ' + (props ? Object.keys(props).join(' ') : props);"
            + " return r; }";

    private final Page plainPage;
    private final Healer healer;

    /** The window and healer of the editor. */
    public TestGMComponent(Page page, Healer healer) {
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

    /**
     * Runs the script until the chart is drawn and returns data (up to 30 s), then maps each point's time (HH:mm)
     * to its value. Fails with what the page has if the data never appears.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Double> getGMDataByJavascriptWithTimeFormat(String jsExecutionScript) {
        // null means "not drawn yet, try again"
        String waitForData = "() => { try { const data = " + jsExecutionScript + ";"
                + " return Array.isArray(data) && data.length > 0 ? data : null; } catch (e) { return null; } }";
        List<Object> graphCoordinatesDataUI;
        try {
            graphCoordinatesDataUI = (List<Object>) plainPage.waitForFunction(waitForData, null,
                    new Page.WaitForFunctionOptions().setTimeout(CHART_WAIT_MS)).jsonValue();
        } catch (TimeoutError e) {
            throw new AssertionError("The chart data did not appear within " + CHART_WAIT_MS / 1000
                    + " s. What the page has: " + plainPage.evaluate(CHART_CHECK), e);
        }

        return graphCoordinatesDataUI.stream()
                .map(t -> t.toString().split(","))
                .collect(Collectors.toMap(str -> str[0].split("=")[1].substring(11, 16),
                        str -> Double.parseDouble(str[1].split("=")[1].replace("}", ""))));
    }
}
