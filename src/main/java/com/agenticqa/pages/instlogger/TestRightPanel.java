package com.agenticqa.pages.instlogger;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.PageComponent;
import com.microsoft.playwright.Page;

/** The panel on the right of the editor, a component: {@code pages.instLogger().editor().rightPanel()}. */
public class TestRightPanel implements PageComponent {

    /** The id of the start time field's group (the element around its hour and minute). */
    static final String START_TIME = "start_time";

    /**
     * The "Dynamic start time" switch (on by default): while it is on, the app sets the start time to the current time
     * every minute, over whatever was typed. Its data-testid.
     */
    static final String DYNAMIC_START_TIME = "start-time-toggle-btn";

    /** The same window as the editor; its locators never heal. */
    private final Page plainPage;

    private final Healer healer;

    /** The window and healer of the editor. */
    public TestRightPanel(Page page, Healer healer) {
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
     * Enters the start time, 24-hour {@code HH:mm}, and checks the field shows it. The clock is stopped first, or the
     * app would put the current time back at the next minute; then the field must settle, because the app sets it
     * once more just after the switch goes off, which would mix with the digits typed.
     */
    public TestRightPanel enterStartTime(String time) {
        stopClock();
        shared().dateTimeFields().waitUntilSettled(START_TIME).enterTime(START_TIME, time);
        return this;
    }

    /** Turns "Dynamic start time" off, so the start time keeps what is entered; nothing to do if it is off already. */
    public TestRightPanel stopClock() {
        shared().switches().turnOff(DYNAMIC_START_TIME);
        return this;
    }
}
