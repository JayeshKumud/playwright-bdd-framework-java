package com.agenticqa.pages.femodule;

import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingLocator;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.pages.PageComponent;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.testng.Assert;

import java.util.Map;

/**
 * Page object of the role page, shown after sign in (or straight away when the login server still has a session),
 * where a role is picked in the role grid. A page of the first window.
 */
public class RolePage implements PageComponent {

    public static final String ROLE_HEADER = "Role";

    private final Page page;
    private final Page plainPage;
    private final Healer healer;

    /** Wraps the window that shows the role page. */
    public RolePage(Page page, Healer healer) {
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

    /** The role grid: the grid with the {@value #ROLE_HEADER} column. Never healed. */
    public Locator roleGrid() {
        return agGrid(ROLE_HEADER).root();
    }

    /**
     * The Select button in the row of the role grid whose {@value #ROLE_HEADER} column shows {@code role}, scrolling
     * the grid down to it if needed; fails if no row does. Never healed: another row's Select button would select another role.
     */
    public Locator selectRoleButton(String role) {
        return agGrid(ROLE_HEADER).waitUntilLoaded().scrollToRow(ROLE_HEADER, role).rows(Map.of(ROLE_HEADER, role))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Select").setExact(true));
    }

    /**
     * Checks the role page is shown: the role grid has loaded (header, a row, no overlay), then the window is ready.
     * If the grid never loads because the login page is shown instead, the failure says so.
     */
    @Override
    public RolePage verifyDisplayed() {
        try {
            agGrid(ROLE_HEADER).waitUntilLoaded();
        } catch (AssertionError notShown) {
            if (HealingLocator.plain(new LoginPage(window(), healer).signInButton()).isVisible()) {
                Assert.fail("The login page is shown, not the role page: sign in first, with pages.login().signIn(...)");
            }
            throw notShown;
        }
        shared().pageLoad().waitUntilReady();
        return this;
    }

    /**
     * Clicks Select in the role's row and waits for the next page to load; the caller checks that page:
     * {@code pages.home().verifyDisplayed()}.
     */
    public void selectRole(String role) {
        shared().pageLoad().clickAndWait(selectRoleButton(role));
    }
}
