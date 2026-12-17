package com.agenticqa.steps.common;

import com.agenticqa.pages.Pages;
import com.agenticqa.pages.window.Window;
import com.agenticqa.pages.window.WindowNavigator;
import com.aventstack.extentreports.cucumber.adapter.ExtentCucumberAdapter;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * Steps that move between the app's windows ({@link WindowNavigator}); after a switch, that window's steps act on
 * it. "I switch to the ... window" looks the window up with {@link Window#of}.
 */
@Slf4j
public class WindowSteps {

    private final WindowNavigator windows;
    private final Pages pages;

    /** Pico injects the window navigator and page objects. */
    public WindowSteps(WindowNavigator windows, Pages pages) {
        this.windows = windows;
        this.pages = pages;
    }

    /** Switches to a window by its option text (or "Home"), opening it from the dropdown if needed. */
    @When("I switch to the {string} window")
    public void switchToWindow(String window) {
        windows.switchToWindow(Window.of(window));
    }

    /** Same as "I switch to the ... window", worded for going back to an open window. */
    @When("I go back to the {string} window")
    public void backToWindow(String window) {
        windows.switchToWindow(Window.of(window));
    }

    /** Closes an open window by its title; if the scenario was on it, the home page is current again. */
    @When("I close the {string} window")
    public void closeWindow(String title) {
        windows.closeWindow(title);
    }

    /** Closes the window the scenario is on; the home page is current again. */
    @When("I close the current window")
    public void closeCurrentWindow() {
        windows.closeWindow();
    }

    /** Opens the Price Booking window from the current window's dropdown: {@code When I open the Price Booking window}. */
    @When("I open the Price Booking window")
    public void openPriceBooking() {
        windows.switchToWindow(Window.PRICE_BOOKING);
    }

    /** Opens the Customer window (its option is in the Price Booking dropdown, so open that first). */
    @When("I open the Customer window")
    public void openCustomer() {
        windows.switchToWindow(Window.CUSTOMER_WINDOW);
    }

    /** Opens the Unique window (from the Price Booking dropdown; it replaces Price Booking in that window). */
    @When("I open the Unique window")
    public void openUnique() {
        windows.switchToWindow(Window.UNIQUE_WINDOW);
    }

    /** Selects bookings and days on the Price window from a table: one row per field, its values across. */
    @When("I apply the search on the Price window")
    public void applySearch(Map<String, List<String>> table) {
        pages.price().applySearchs(values(table, "bookings"), values(table, "days"));
    }

    /** The non-empty values of one row of the table, or an empty list if the row is missing. */
    private static List<String> values(Map<String, List<String>> table, String field) {
        return table.getOrDefault(field, List.of()).stream()
                .filter(value -> value != null && !value.isBlank())
                .toList();
    }

    /**
     * Only reports, in the log and the Extent report, whether a window is open and loaded right now; never waits or
     * fails. To fail when it is not there, use a Verify step.
     */
    @When("I check whether the {string} window is open")
    public void checkWindowOpen(String title) {
        String result = "Window '%s': open = %s, loaded = %s"
                .formatted(title, windows.isOpen(title), windows.isLoaded(title));
        log.info(result);
        if (ExtentCucumberAdapter.getCurrentStep() != null) ExtentCucumberAdapter.addTestStepLog(result);
    }

    /** Checks the Price window is shown and ready, for example after going back to it. */
    @Then("Verify Price window is displayed")
    public void priceWindowDisplayed() {
        pages.price().verifyDisplayed();
    }

    /** Clicks the filter button of the Price window: {@code When I open the filter on the Price window}. */
    @When("I open the filter on the Price window")
    public void openFilter() {
        pages.price().openFilter();
    }
}
