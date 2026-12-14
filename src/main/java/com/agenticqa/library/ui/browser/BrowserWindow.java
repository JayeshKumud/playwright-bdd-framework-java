package com.agenticqa.library.ui.browser;

import com.agenticqa.config.Config;
import com.google.gson.JsonObject;
import com.microsoft.playwright.CDPSession;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Maximizes a page's window and makes the page fill it: {@code BrowserWindow.maximize(page)}, {@code resize(page)};
 * gives it a fixed size: {@code resize(page, 1280, 720)}.
 * Uses the Chrome DevTools Protocol, so chromium and edge only; other browsers log a note.
 */
public final class BrowserWindow {

    /** Each page's window frame size, measured before maximizing (weak keys, synchronized for parallel scenarios). */
    private static final Map<Page, int[]> FRAMES = Collections.synchronizedMap(new WeakHashMap<>());

    private BrowserWindow() {}

    /** Maximizes the page's window, like its maximize button; nothing to do without a real chromium/edge window. */
    public static void maximize(Page page) {
        if (!hasRealWindow()) return;
        frame(page);
        setWindowState(page, "maximized");
    }

    /**
     * Makes a fixed-size page fill its window (it keeps its old size when the window grows), re-maximizing the window
     * if it was maximized; a page without a fixed size already follows its window.
     */
    public static void resize(Page page) {
        if (!hasRealWindow() || page.viewportSize() == null) return;
        int[] frame = frame(page);
        int width = intOf(page, "() => outerWidth") - frame[0];
        int height = intOf(page, "() => outerHeight") - frame[1];
        boolean maximized = "maximized".equals(windowState(page));
        page.setViewportSize(width, height);
        if (maximized) setWindowState(page, "maximized");
    }

    /**
     * Gives the page's window the size width x height, restoring it to normal first (Chrome refuses to resize a
     * maximized, minimized or fullscreen window), and makes a fixed-size page fill it. Headless, firefox and webkit
     * have no window to resize this way, so there the page itself gets width x height.
     */
    public static void resize(Page page, int width, int height) {
        if (!hasRealWindow()) {
            page.setViewportSize(width, height);
            return;
        }
        int[] frame = frame(page);
        JsonObject normal = new JsonObject();
        normal.addProperty("windowState", "normal");
        JsonObject size = new JsonObject();
        size.addProperty("width", width);
        size.addProperty("height", height);
        if (!setWindowBounds(page, normal, "normal") || !setWindowBounds(page, size, width + "x" + height)) {
            page.setViewportSize(width, height); // the window cannot be moved here (virtual display, CI): size the page
            return;
        }
        if (page.viewportSize() != null) page.setViewportSize(width - frame[0], height - frame[1]);
    }

    /** True for a headed chromium or edge run: only then is there a window the DevTools Protocol can move. */
    private static boolean hasRealWindow() {
        return hasRealWindow(Config.getBrowser(), Config.isHeadless());
    }

    /** True if the browser is chromium or edge and the run is headed. */
    public static boolean hasRealWindow(String browser, boolean headless) {
        String name = browser.toLowerCase();
        return !headless && (name.equals("chromium") || name.equals("edge"));
    }

    /** The page's window frame, measured on first use, while the window still has the size Playwright gave it. */
    private static int[] frame(Page page) {
        return FRAMES.computeIfAbsent(page, p -> {
            List<?> size = (List<?>) p.evaluate("() => [outerWidth - innerWidth, outerHeight - innerHeight]");
            return new int[] {((Number) size.get(0)).intValue(), ((Number) size.get(1)).intValue()};
        });
    }

    private static int intOf(Page page, String script) {
        return ((Number) page.evaluate(script)).intValue();
    }

    /** @return the window state ("normal", "maximized", ...), or null if it cannot be read */
    private static String windowState(Page page) {
        try {
            CDPSession session = page.context().newCDPSession(page);
            try {
                JsonObject params = new JsonObject();
                params.addProperty("windowId", windowId(session));
                return session.send("Browser.getWindowBounds", params)
                        .getAsJsonObject("bounds").get("windowState").getAsString();
            } finally {
                session.detach();
            }
        } catch (PlaywrightException e) {
            return null;
        }
    }

    private static void setWindowState(Page page, String state) {
        JsonObject bounds = new JsonObject();
        bounds.addProperty("windowState", state);
        setWindowBounds(page, bounds, state);
    }

    /**
     * Sends one Browser.setWindowBounds; Chrome takes either a window state or a size per call, not both.
     *
     * @return false if the browser refused (no real window, or not chromium/edge); the reason is logged
     */
    private static boolean setWindowBounds(Page page, JsonObject bounds, String what) {
        try {
            CDPSession session = page.context().newCDPSession(page);
            try {
                JsonObject params = new JsonObject();
                params.addProperty("windowId", windowId(session));
                params.add("bounds", bounds);
                session.send("Browser.setWindowBounds", params);
                return true;
            } finally {
                session.detach();
            }
        } catch (PlaywrightException e) {
            System.out.println("[BROWSER] could not set the window " + what + " (chromium and edge only): "
                    + e.getMessage().lines().findFirst().orElse(""));
            return false;
        }
    }

    private static int windowId(CDPSession session) {
        return session.send("Browser.getWindowForTarget").get("windowId").getAsInt();
    }
}
