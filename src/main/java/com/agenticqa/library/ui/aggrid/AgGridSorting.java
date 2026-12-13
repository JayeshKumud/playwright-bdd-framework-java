package com.agenticqa.library.ui.aggrid;

import lombok.extern.slf4j.Slf4j;
import com.agenticqa.library.ui.CommonActions;
import com.agenticqa.library.ui.aggrid.SortOrder.DateOrder;
import com.agenticqa.library.ui.aggrid.SortOrder.Direction;
import com.agenticqa.library.ui.aggrid.SortOrder.Kind;
import com.agenticqa.library.ui.aggrid.SortOrder.OutOfOrder;
import com.microsoft.playwright.Locator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static com.agenticqa.library.ui.aggrid.AgGridHelpers.firstLine;

/**
 * A grid's sorting: sort a column by its header and check its values are in that order.
 * {@code pages.price().agGrid().waitUntilLoaded().sorting().verify(List.of("Header 1", "Header 2"))}
 */
@Slf4j
public final class AgGridSorting {

    /** How many header clicks a sort may take: AG Grid goes none, ascending, descending, none. */
    private static final int SORT_CLICKS = 3;

    /** The line that starts a column's list of values in a sorting failure. */
    private static final String SHOWN_LIST = "Every value shown, top to bottom:";

    private final AgGrid grid;

    /** @param grid the grid whose sorting this is */
    AgGridSorting(AgGrid grid) {
        this.grid = grid;
    }

    /** Clicks a column's header until it is sorted that way (by aria-sort if present, else its values); 3 tries. */
    public AgGridSorting sort(String header, Direction direction, Kind kind, DateOrder order) {
        Locator cell = grid.headerCell(header);
        CommonActions.assertVisible(cell, "the column '" + header + "' of " + grid.name());
        String label = AgGrid.partSelector("headerLabel");
        Locator target = label == null ? cell : cell.locator(label).first();
        List<String> seen = new ArrayList<>();
        for (int click = 0; click < SORT_CLICKS; click++) {
            if (isSorted(header, direction, kind, order)) return this;
            target.click();
            String state = cell.getAttribute("aria-sort");
            seen.add(state == null ? "no aria-sort" : state);
            // the grid sorts after the click: wait a moment for its state
            poll(() -> isSorted(header, direction, kind, order), 2_000);
        }
        if (isSorted(header, direction, kind, order)) return this;
        throw new AssertionError("Could not sort the column '" + header + "' of " + grid.name() + " "
                + direction.fullName() + ": after " + SORT_CLICKS + " clicks on its header it was " + seen
                + ". Is the column sortable?");
    }

    /**
     * Checks a column's values are sorted that way, top to bottom; equal values may be in any order, empty cells
     * are skipped. The failure names the first pair out of order.
     */
    public AgGridSorting verifySorted(String header, Direction direction, Kind kind, DateOrder order) {
        String what = "the column '" + header + "' of " + grid.name();
        String[] last = {""};
        Object[] lastState = new Object[3];   // values, kind, out of order
        boolean sorted = poll(() -> {
            List<String> values = grid.columnValues(header).stream().filter(v -> !v.isBlank()).toList();
            if (values.size() < 2) {
                last[0] = what + " shows " + values.size() + " value(s): at least two are needed to check sorting";
                lastState[1] = null;
                return false;
            }
            Kind used = kind != null ? kind : SortOrder.detectKind(values, order);
            OutOfOrder wrong;
            try {
                wrong = SortOrder.firstOutOfOrder(values, direction, used, order);
            } catch (IllegalArgumentException notOfKind) {
                last[0] = what + " has a value that is not a " + used.name().toLowerCase() + ": " + notOfKind.getMessage();
                lastState[1] = null;
                return false;
            }
            lastState[0] = values;
            lastState[1] = used;
            lastState[2] = wrong;
            last[0] = wrong == null ? "" : what + " is not sorted " + direction.fullName() + " (as "
                    + used.name().toLowerCase() + "s): value " + wrong.position() + " " + shown(wrong.first(), used, order)
                    + " comes before " + shown(wrong.second(), used, order)
                    + (kind != null ? "" : notRead(values, used, order));
            return wrong == null;
        }, 5_000);
        if (sorted) return this;
        if (lastState[1] == null) throw new AssertionError(last[0]);
        @SuppressWarnings("unchecked")
        String list = shownList((List<String>) lastState[0], (Kind) lastState[1], order, (OutOfOrder) lastState[2]);
        log.error("{} {}, compared as {}s. {}", what, direction.fullName(), lastState[1], list);
        throw new AssertionError(last[0] + "\n" + list);
    }

    /**
     * Sorts each column ascending then descending and checks both; fails once at the end. A null kind is worked
     * out from the values; use a LinkedHashMap to keep the order.
     */
    public AgGridSorting verify(Map<String, Kind> columns, DateOrder order) {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, Kind> column : columns.entrySet()) {
            for (Direction direction : SortOrder.directions()) {
                try {
                    sort(column.getKey(), direction, column.getValue(), order);
                    verifySorted(column.getKey(), direction, column.getValue(), order);
                } catch (RuntimeException | AssertionError e) {
                    String message = e.getMessage() == null ? e.toString() : e.getMessage();
                    String shown = message.contains(SHOWN_LIST) ? message : firstLine(e);
                    failures.add("- " + column.getKey() + " " + direction.fullName() + ": " + shown.replace("\n", "\n  "));
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new AssertionError("Sorting failed in " + failures.size() + " of "
                    + columns.size() * SortOrder.directions().size() + " checks of " + grid.name() + ":\n"
                    + String.join("\n", failures));
        }
        return this;
    }

    /** {@link #verify(Map, DateOrder)} with every kind worked out from the values. */
    public AgGridSorting verify(List<String> headers) {
        Map<String, Kind> columns = new LinkedHashMap<>();
        headers.forEach(header -> columns.put(header, null));
        return verify(columns, null);
    }

    /** Whether the column is sorted that way now: its aria-sort if it has one, else its values. */
    private boolean isSorted(String header, Direction direction, Kind kind, DateOrder order) {
        String state = grid.headerCell(header).getAttribute("aria-sort");
        if (state != null) return state.equals(direction.fullName());
        List<String> values = grid.columnValues(header).stream().filter(v -> !v.isBlank()).toList();
        if (values.size() < 2) return false;
        Kind used = kind != null ? kind : SortOrder.detectKind(values, order);
        try {
            return SortOrder.firstOutOfOrder(values, direction, used, order) == null;
        } catch (IllegalArgumentException notOfKind) {
            return false;
        }
    }

    /** A value whole, with what a date or a time was read as. */
    private static String shown(String value, Kind kind, DateOrder order) {
        String read = SortOrder.readAs(kind, value, order);
        return SortOrder.quoted(value) + (read == null ? "" : " (read as " + read + ")");
    }

    /** A column's values as a numbered list for a sorting failure, the two out of order marked. */
    private static String shownList(List<String> values, Kind kind, DateOrder order, OutOfOrder wrong) {
        StringBuilder list = new StringBuilder(SHOWN_LIST);
        for (int i = 0; i < values.size(); i++) {
            boolean marked = wrong != null && (i + 1 == wrong.position() || i == wrong.position());
            list.append("\n  ").append(i + 1).append(". ").append(shown(values.get(i), kind, order))
                    .append(marked ? "   <- out of order" : "");
        }
        return list.toString();
    }

    /** The values that kept a mostly-date column from being compared as dates, else an empty string. */
    private static String notRead(List<String> values, Kind kind, DateOrder order) {
        if (kind == Kind.NUMBER || kind == Kind.DATE || kind == Kind.TIME) return "";
        for (Kind tried : new Kind[] {Kind.DATE, Kind.TIME}) {
            List<String> not = values.stream()
                    .filter(v -> tried == Kind.DATE ? SortOrder.asDate(v, order) == null : SortOrder.asTime(v) == null)
                    .toList();
            if (!not.isEmpty() && not.size() * 2 <= values.size()) {
                String listed = not.stream().limit(5).map(SortOrder::quoted).collect(Collectors.joining(", "));
                String more = not.size() > 5 ? " and " + (not.size() - 5) + " more" : "";
                return ". Not compared as " + tried.name().toLowerCase() + "s: " + not.size() + " of " + values.size()
                        + " values " + (not.size() == 1 ? "is" : "are") + " not one: " + listed + more;
            }
        }
        return "";
    }

    /** Checks a condition every 100 ms until it holds or the time is up. */
    private boolean poll(BooleanSupplier condition, int timeoutMs) {
        return AgGridHelpers.poll(grid.page(), condition, timeoutMs);
    }
}
