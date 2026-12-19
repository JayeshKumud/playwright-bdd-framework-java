package com.agenticqa.pages.instlogger;

import com.agenticqa.core.TestSession;
import com.agenticqa.pages.Pages;
import com.agenticqa.pages.window.WindowNavigator;
import com.microsoft.playwright.Page;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.expectThrows;

/**
 * The Inst Logger window page and its components (editor, graph, right panel): all of them work on the Inst Logger
 * window, never on the first one.
 */
public class InstLoggerPageTest {

    /** A field whose parts take typed digits, like the app's ("1" shows 01, then "7" shows 17). */
    private static final String TIME_FIELD = """
            <div id="start_time" role="group"></div>
            <script>
              const group = document.getElementById('start_time');
              for (const [type, value] of [['hour', '09'], ['minute', '17']]) {
                const part = document.createElement('span');
                part.tabIndex = 0;
                part.dataset.type = type;
                part.textContent = value;
                const max = type === 'hour' ? 23 : 59;
                let typed = '';
                part.addEventListener('focus', () => typed = '');
                part.addEventListener('keydown', e => {
                  if (!/^[0-9]$/.test(e.key)) return;
                  typed = Number(typed + e.key) > max ? e.key : typed + e.key;
                  part.textContent = typed.padStart(2, '0');
                  if (typed.length === 2) part.nextElementSibling?.focus();
                });
                group.append(part, ' ');
              }
            </script>""";

    private static final String HOME = "<title>Home</title>"
            + "<button id=\"logger\" onclick=\"const w = window.open('about:blank', 'logger');"
            + " w.document.write('<title>Inst Logger</title><p>Inst Logger</p>'); w.document.close();\">Inst Logger</button>"
            + TIME_FIELD;

    /**
     * The Inst Logger window: the same time field, a "Dynamic start time" switch built like React Aria's (on by
     * default, its input hidden) that, while on, puts a clock time (08:41) back into the field every 300 ms (the app
     * does it every minute); 400 ms after it is turned off, the app sets the field once more (01:18). Chart data
     * arrives after half a second.
     */
    private static final String INST_LOGGER = "<title>Inst Logger</title>" + TIME_FIELD + """
            <div data-testid="start-time-toggle-btn" data-rac data-selected="true">
              <label class="react-aria-SwitchButton" data-selected="true">
                <span style="clip: rect(0 0 0 0); position: absolute; width: 1px; height: 1px; overflow: hidden">
                  <input type="checkbox" role="switch" checked></span>
                <span data-slot="label">Dynamic start time</span>
              </label>
            </div>
            <script>
              const toggle = document.querySelector('[data-testid=start-time-toggle-btn]');
              toggle.querySelector('input').addEventListener('change', e => {   // React Aria drops it when off
                for (const el of [toggle, toggle.querySelector('label')]) {
                  if (e.target.checked) el.setAttribute('data-selected', 'true');
                  else el.removeAttribute('data-selected');
                }
                if (!e.target.checked) setTimeout(() => {
                  const [hour, minute] = document.querySelectorAll('#start_time span');
                  hour.textContent = '01';
                  minute.textContent = '18';
                }, 400);
              });
              setInterval(() => {
                if (toggle.getAttribute('data-selected') !== 'true') return;
                const [hour, minute] = document.querySelectorAll('#start_time span');
                hour.textContent = '08';
                minute.textContent = '41';
              }, 300);
              setTimeout(() => window.chartData = [{x: '2026-12-18T10:30:00', y: 1.5}, {x: '2026-12-18T11:00:00', y: 2.25}], 500);
            </script>""";

    private TestSession session;
    private Pages pages;
    private Page first;
    private Page logger;

    @BeforeMethod
    public void openInstLogger() {
        session = new TestSession();
        pages = new Pages(session);
        WindowNavigator windows = new WindowNavigator(session, pages);
        first = session.page();
        first.setContent(HOME);
        logger = windows.open(() -> first.click("#logger"), TestInstLoggerPage.PAGE_TITLE);
        logger.setContent(INST_LOGGER);
    }

    @AfterMethod(alwaysRun = true)
    public void closeSession() {
        session.close(false);
    }

    @Test
    public void theWindowPageAndAllItsComponentsUseTheInstLoggerWindow() {
        TestInstLoggerPage instLogger = pages.instLogger();
        assertSame(instLogger.window(), logger);
        assertSame(instLogger.editor().window(), logger);
        assertSame(instLogger.editor().graph().window(), logger);         // a component of a component
        assertSame(instLogger.editor().rightPanel().window(), logger);
        assertSame(pages.testEditor().rightPanel().window(), logger);     // the Pages shortcut
    }

    @Test
    public void theRightPanelEntersTheTimeInTheInstLoggerWindowOnly() {
        pages.testEditor().rightPanel().enterStartTime("00:25");
        logger.waitForTimeout(1000);   // the clock would have put its time back by now
        assertEquals(logger.locator("#start_time").innerText().strip(), "00 25");
        assertEquals(dynamicStartTime(), null);   // switched off
        assertEquals(first.locator("#start_time").innerText().strip(), "09 17");   // the first window is untouched
    }

    @Test
    public void stoppingTheClockTwiceLeavesItOff() {
        TestRightPanel panel = pages.testEditor().rightPanel();
        panel.stopClock();
        panel.stopClock();   // already off: not clicked again
        assertEquals(dynamicStartTime(), null);
    }

    /** The switch's data-selected: "true" while on, none when off. */
    private String dynamicStartTime() {
        return logger.locator("[data-testid=start-time-toggle-btn]").getAttribute("data-selected");
    }

    @Test
    public void theGraphWaitsForItsDataOnTheInstLoggerWindow() {
        Map<String, Double> data = pages.testEditor().graph().getGMDataByJavascriptWithTimeFormat("window.chartData");
        assertEquals(data, Map.of("10:30", 1.5, "11:00", 2.25));
    }

    @Test
    public void pagesRefuseTheComponents() {
        expectThrows(IllegalArgumentException.class, () -> pages.get(TestEditor.class));
        expectThrows(IllegalArgumentException.class, () -> pages.get(TestGMComponent.class));
        expectThrows(IllegalArgumentException.class, () -> pages.get(TestRightPanel.class));
    }
}
