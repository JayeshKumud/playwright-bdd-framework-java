package com.agenticqa.pages.components.shared;

import com.agenticqa.config.Config;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.library.ui.UiAssertions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.List;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;
import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * On/off switches (React Aria Switch), found by their {@code data-testid}:
 * {@code shared().switches().turnOff("start-time-toggle-btn")}, {@code turnOn(testId)}, {@code isOn(testId)}. React
 * Aria marks a switch that is on with {@code data-selected="true"} and drops the attribute when it is off; its own
 * input is hidden, so the visible label is clicked. The data-testid may be on the switch or on an element around it.
 */
public final class Switches {

    /** What a switch that is on shows: a ticked input, or React Aria's or ARIA's mark for on. */
    private static final String ON =
            "input:checked, [data-selected='true'], [aria-checked='true'], [aria-pressed='true']";

    /** The window; its locators never heal (a similar switch must not replace another). */
    private final Page plainPage;

    /** Binds the switches to a window. */
    public Switches(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /** The switch with this data-testid, or the element around it that has the data-testid. */
    public Locator byTestId(String testId) {
        return plainPage.locator("[data-testid='" + quoted(testId) + "']");
    }

    /** Whether the switch is on now, without waiting (it waits for the switch to be there). */
    public boolean isOn(String testId) {
        byTestId(testId).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return whenOn(testId).count() > 0;
    }

    /** Waits up to ui.waits.assertionMs until the switch is shown and enabled, else fails naming it. */
    public Switches waitUntilReady(String testId) {
        return waitUntilReady(testId, Config.getAssertionMs());
    }

    /** {@link #waitUntilReady(String)} with its own wait, for a switch that takes longer. */
    public Switches waitUntilReady(String testId, double timeoutMs) {
        long end = System.currentTimeMillis() + (long) timeoutMs;
        String what = "the switch '" + testId + "'";
        Locator toggle = byTestId(testId);
        UiAssertions.assertVisible(toggle, what, timeoutMs);
        UiAssertions.assertEnabled(clickTarget(toggle), what, Math.max(1, end - System.currentTimeMillis()));
        return this;
    }

    /** Turns the switch on, and checks it is; nothing is clicked if it is on already. */
    public Switches turnOn(String testId) {
        return turn(testId, true);
    }

    /** Turns the switch off, and checks it is; nothing is clicked if it is off already. */
    public Switches turnOff(String testId) {
        return turn(testId, false);
    }

    /** {@link #turnOn(String)} for a slow switch, waiting up to timeoutMs until it is ready: {@code turnOn("item-toggle", 30_000)}. */
    public Switches turnOn(String testId, double timeoutMs) {
        return waitUntilReady(testId, timeoutMs).turnOn(testId);
    }

    /** {@link #turnOff(String)} for a slow switch, waiting up to timeoutMs until it is ready. */
    public Switches turnOff(String testId, double timeoutMs) {
        return waitUntilReady(testId, timeoutMs).turnOff(testId);
    }

    /** Clicks the switch if it is not in the wanted state, then waits until it is. */
    private Switches turn(String testId, boolean on) {
        Locator toggle = byTestId(testId);
        if (isOn(testId) != on) {
            clickTarget(toggle).click();
        }
        try {
            assertThat(whenOn(testId)).hasCount(on ? 1 : 0);
        } catch (AssertionError otherState) {
            throw new AssertionError("Expected the switch '" + testId + "' to be " + (on ? "on" : "off")
                    + ", but it is still " + (on ? "off" : "on"), otherState);
        }
        return this;
    }

    /** The switch only while it is on: the element with the data-testid, or one inside it, says so. */
    private Locator whenOn(String testId) {
        return byTestId(testId).and(plainPage.locator(":is(" + ON + "), :has(" + ON + ")"));
    }

    /** The label around the hidden input, or the button; else any label inside; else the switch itself. */
    private static Locator clickTarget(Locator toggle) {
        for (String inside : List.of("label:has(input), button", "label")) {
            Locator target = toggle.locator(inside).first();
            if (target.count() > 0) return target;
        }
        return toggle;
    }
}
