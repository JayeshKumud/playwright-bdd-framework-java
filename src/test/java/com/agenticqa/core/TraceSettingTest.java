package com.agenticqa.core;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/** ui.trace: off records and saves no trace, failed (the default) keeps failed scenarios' traces, always keeps all. */
public class TraceSettingTest {

    private Path saved;

    @BeforeMethod
    public void noVideo() {
        System.setProperty("ui.video", "off");   // only the trace matters here
    }

    @AfterMethod(alwaysRun = true)
    public void cleanUp() throws Exception {
        System.clearProperty("ui.trace");
        System.clearProperty("ui.video");
        if (saved != null) Files.deleteIfExists(saved);
        saved = null;
    }

    @Test
    public void offSavesNoTraceEvenForAFailedScenario() {
        System.setProperty("ui.trace", "off");
        assertNull(runScenario(true));
    }

    @Test
    public void failedKeepsTheTraceOfAFailedScenarioOnly() {
        System.setProperty("ui.trace", "failed");
        assertNull(runScenario(false));
        saved = runScenario(true);
        assertNotNull(saved);
        assertTrue(Files.exists(saved), saved.toString());
    }

    @Test
    public void theDefaultIsFailed() {
        assertNull(runScenario(false));
        saved = runScenario(true);
        assertNotNull(saved);
    }

    @Test
    public void alwaysKeepsTheTraceOfAPassedScenarioToo() {
        System.setProperty("ui.trace", "always");
        saved = runScenario(false);
        assertNotNull(saved);
        assertTrue(Files.exists(saved), saved.toString());
    }

    /** A scenario that shows a page and ends passed or failed; the trace file it saved, or null. */
    private static Path runScenario(boolean failed) {
        TestSession session = new TestSession();
        session.page().setContent("<p>A scenario</p>");
        return session.close(failed).trace();
    }
}
