package com.agenticqa.pages.femodule;

import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** PricePage's grid rows filtered by a div in their Price cell. No application needed. */
public class PricePageGridTest {

    /** Two rows of Unit A, only the second with the marker div in Price; Unit B has it in another column. */
    private static final String PAGE = """
            <html><body><div class="ag-root-wrapper">
              <div class="ag-header">
                <div class="ag-header-cell" col-id="unit"><span class="ag-header-cell-text">Unit</span></div>
                <div class="ag-header-cell" col-id="price"><span class="ag-header-cell-text">Price</span></div>
                <div class="ag-header-cell" col-id="pick"><span class="ag-header-cell-text">Pick</span></div>
              </div>
              <div class="ag-center-cols-container">%s%s%s</div>
            </div></body></html>""".formatted(
            row(0, "Unit A", "<div>10</div>", ""),
            row(1, "Unit A", "<div class='cell marker-a81f'>20</div>", ""),
            row(2, "Unit B", "<div>30</div>", "<div class='marker-a81f'></div>"));

    private Playwright playwright;
    private Browser browser;
    private PricePage pricePage;

    private static String row(int index, String unit, String price, String besideCheckbox) {
        return """
                <div class="ag-row" role="row" row-index="%d">
                  <div class="ag-cell" col-id="unit">%s</div>
                  <div class="ag-cell" col-id="price">%s</div>
                  <div class="ag-cell" col-id="pick"><input type="checkbox" id="pick-%d">%s</div>
                </div>""".formatted(index, unit, price, index, besideCheckbox);
    }

    @BeforeClass
    public void openPage() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
        Page page = browser.newPage();
        page.setContent(PAGE);
        pricePage = new PricePage(page, new Healer());
    }

    @AfterClass(alwaysRun = true)
    public void close() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @Test
    public void onlyRowsWithTheDivInTheirPriceCellAreFound() {
        List<Locator> checkboxes = pricePage.checkboxesWithPriceDiv(List.of("Unit A", "Unit B"), "marker", "Pick");

        assertEquals(checkboxes.stream().map(checkbox -> checkbox.getAttribute("id")).toList(), List.of("pick-1"));
    }

    @Test
    public void failsWhenNoRowHasTheDiv() {
        AssertionError error = expectThrows(AssertionError.class,
                () -> pricePage.checkboxesWithPriceDiv(List.of("Unit B"), "marker", "Pick"));

        assertTrue(error.getMessage().startsWith("No Price grid row of the units [Unit B]"), error.getMessage());
    }
}
