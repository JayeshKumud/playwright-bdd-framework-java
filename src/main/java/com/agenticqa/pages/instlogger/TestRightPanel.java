package com.agenticqa.pages.instlogger;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.PageComponent;
import com.microsoft.playwright.Page;

/** The panel on the right of the editor, a component: {@code pages.instLogger().editor().rightPanel()}. */
public class TestRightPanel implements PageComponent {

    /** The id of the start time field's group (the element around its hour and minute). */
    static final String START_TIME = "start_time";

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

    /** Enters the start time, 24-hour {@code HH:mm}, and checks the field shows it. */
    public TestRightPanel enterStartTime(String time) {
        shared().dateTimeFields().enterTime(START_TIME, time);
        return this;
    }
}
