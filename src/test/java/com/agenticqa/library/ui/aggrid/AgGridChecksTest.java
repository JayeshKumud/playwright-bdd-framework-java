package com.agenticqa.library.ui.aggrid;

import com.agenticqa.library.ui.aggrid.SortOrder.Direction;
import com.agenticqa.library.ui.aggrid.SortOrder.Kind;
import com.agenticqa.library.healing.FingerprintStore;
import com.agenticqa.library.healing.Healer;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * {@link AgGridColumns}, {@link AgGridFilters} and {@link AgGridSorting} on small grids in AG Grid's markup (the same fixtures as the TypeScript framework's
 * AgGridChecks.test.ts): columns shown and resized, filters, sorting. No application needed.
 */
public class AgGridChecksTest {

    /**
     * A small grid: a Select checkbox, Name and Email columns with filter buttons, and a resize handle on the right
     * edge of Name that resizes it as the mouse drags it, within its data-min and data-max.
     */
    private static final String AG_GRID = """
  <style>.ag-header-cell, .ag-cell { display: inline-block; width: 100px; } .ag-header-cell { position: relative; } .ag-header-cell-resize { position: absolute; right: 0; top: 0; width: 6px; height: 100%; }</style>
  <div class="ag-root-wrapper">
    <div class="ag-header">
      <div class="ag-header-cell" col-id="select"><span class="ag-header-cell-text">Select</span></div>
      <div class="ag-header-cell" col-id="name" data-min="60" data-max="250"><span class="ag-header-cell-text">Name</span>
        <button class="ag-header-cell-filter-button" onclick="this.dataset.clicked='yes'">F</button><span class="ag-header-cell-resize"></span></div>
      <div class="ag-header-cell" col-id="email"><span class="ag-header-cell-text">Email</span>
        <button class="ag-header-cell-filter-button">F</button></div>
    </div>
    <div class="ag-center-cols-container">
      <div class="ag-row" row-index="0"><div class="ag-cell" col-id="select"><input type="checkbox"></div>
        <div class="ag-cell" col-id="name">Ada Lovelace</div><div class="ag-cell" col-id="email"><a href="#ada" onclick="this.dataset.clicked='yes'">ada@example.com</a></div></div>
      <div class="ag-row" row-index="1"><div class="ag-cell" col-id="select"><input type="checkbox"></div>
        <div class="ag-cell" col-id="name">Alan Turing</div><div class="ag-cell" col-id="email"><a href="#alan">alan@example.com</a></div></div>
    </div>
  </div>
  <script>
    for (const handle of document.querySelectorAll('.ag-header-cell-resize')) {
      handle.addEventListener('mousedown', (down) => {
        down.preventDefault(); // as AG Grid: a resize selects no text
        const cell = handle.closest('.ag-header-cell');
        const start = cell.getBoundingClientRect().width;
        const min = Number(cell.dataset.min || 0), max = Number(cell.dataset.max || Infinity);
        const move = (e) => { cell.style.width = Math.min(max, Math.max(min, start + e.clientX - down.clientX)) + 'px'; };
        document.addEventListener('mousemove', move);
        document.addEventListener('mouseup', () => document.removeEventListener('mousemove', move), { once: true });
      });
    }
  </script>""";

    /**
     * A filterable grid: its filter popup has a checkbox per value. window.selectAll adds "(Select All)" and a search
     * box, window.tree makes tree items (named their text and "Filter Value", as AG Grid's), window.treeCheckbox puts
     * a checkbox inside each, window.broken makes the grid ignore the Count filter.
     */
    private static final String FILTER_GRID = ("""
  <div class="ag-root-wrapper">
    <div class="ag-header">%FILTER_HEADERS%</div>
    <div class="ag-center-cols-container"></div>
  </div>
  <div class="ag-filter" hidden></div>
  <script>
    const rows = [
      { name: 'Ada', time: '21:01', count: '251' },
      { name: 'Alan', time: '09:15', count: '251' },
      { name: 'Grace', time: '21:01', count: '300' },
    ];
    const keys = ['name', 'time', 'count'];
    const valuesOf = (k) => [...new Set(rows.map((r) => r[k]))];
    const chosen = {};
    for (const k of keys) chosen[k] = new Set(window.selectAll ? valuesOf(k) : []);
    const render = () => {
      // broken: the grid ignores the Count filter, whatever its checkboxes say
      const filtered = keys.filter((k) => !(k === 'count' && window.broken));
      const shown = rows.filter((r) => filtered.every((k) => (window.selectAll ? chosen[k].has(r[k]) : chosen[k].size === 0 || chosen[k].has(r[k]))));
      document.querySelector('.ag-center-cols-container').innerHTML = shown
        .map((r, i) => '<div class="ag-row" row-index="' + i + '">' +
          keys.map((k) => '<div class="ag-cell" col-id="' + k + '">' + r[k] + '</div>').join('') +
          '</div>')
        .join('');
    };
    render();
    const popup = document.querySelector('.ag-filter');
    let searched = '';
    const draw = (k) => {
      const all = valuesOf(k);
      const listed = window.selectAll ? all.filter((v) => v.includes(searched)).slice(0, searched ? undefined : 1) : all;
      const part = chosen[k].size > 0 && chosen[k].size < all.length;
      if (window.tree) {
        // as AG Grid: each tree item named its text and "Filter Value", its text in a label inside it; with
        // treeCheckbox, also a checkbox "Press SPACE to toggle" inside it, the only thing that ticks it
        const box = window.treeCheckbox
          ? '<input type="checkbox" aria-label="Press SPACE to toggle" style="opacity: 0">' : '';
        const item = (data, on, text) => '<div role="treeitem" ' + data + ' aria-checked="' + on +
          '" aria-label="' + text + ' Filter Value"><span class="ag-icon"></span><span>' + text + '</span>' + box + '</div>';
        popup.querySelector('.list').innerHTML =
          '<div role="tree">' +
          item('data-all="yes"', part ? 'mixed' : chosen[k].size === all.length, '(Select All)') +
          listed.map((v) => item('data-v="' + v + '"', chosen[k].has(v), v)).join('') +
          '</div>';
        for (const input of popup.querySelectorAll('[role=treeitem] input')) {
          const state = input.closest('[role=treeitem]').getAttribute('aria-checked');
          input.checked = state === 'true';
          input.indeterminate = state === 'mixed';
        }
        return;
      }
      popup.querySelector('.list').innerHTML =
        (window.selectAll ? '<label><input type="checkbox" data-all="yes">(Select All)</label>' : '') +
        listed.map((v) => '<label><input type="checkbox" data-v="' + v + '">' + v + '</label>').join('');
      for (const box of popup.querySelectorAll('input')) {
        if (box.dataset.all) {
          box.checked = chosen[k].size === all.length;
          box.indeterminate = chosen[k].size > 0 && chosen[k].size < all.length;
        } else box.checked = chosen[k].has(box.dataset.v);
      }
    };
    for (const button of document.querySelectorAll('.ag-header-cell-filter-button')) {
      button.addEventListener('click', () => {
        const k = button.closest('.ag-header-cell').getAttribute('col-id');
        searched = '';
        popup.innerHTML = (window.selectAll ? '<div class="ag-mini-filter"><input placeholder="Search..."></div>' : '') +
          '<div class="list"></div>';
        const search = popup.querySelector('.ag-mini-filter input');
        if (search) search.oninput = () => { searched = search.value; draw(k); };
        draw(k);
        const set = (target, on) => {
          if (target.dataset.all) chosen[k] = new Set(on ? valuesOf(k) : []);
          else if (on) chosen[k].add(target.dataset.v);
          else chosen[k].delete(target.dataset.v);
          draw(k);
          render();
        };
        popup.onchange = (e) => {
          if (e.target.matches('input[type=checkbox]')) set(e.target.closest('[data-v], [data-all]'), e.target.checked);
        };
        popup.onclick = (e) => {
          const item = e.target.closest('[role=treeitem]');
          if (item && !window.treeCheckbox) set(item, item.getAttribute('aria-checked') !== 'true');
        };
        popup.hidden = false;
      });
    }
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') popup.hidden = true; });
  </script>""").replace("%FILTER_HEADERS%", filterHeaders("Name", "Time", "Count"));

    private static final String SELECT_ALL_GRID = "<script>window.selectAll = true;</script>" + FILTER_GRID;
    private static final String TREE_GRID = "<script>window.selectAll = true; window.tree = true;</script>" + FILTER_GRID;

    /**
     * TREE_GRID as AG Grid builds it: each tree item holds a checkbox labelled "Press SPACE to toggle", and only a
     * click on that checkbox ticks or unticks the item (a click on its text does nothing).
     */
    private static final String TREE_CHECKBOX_GRID = "<script>window.treeCheckbox = true;</script>" + TREE_GRID;

    /**
     * A grid whose Created column holds dates (22/03/2024) and whose filter is AG Grid's tree list by year: "(Select
     * All)", 2023 and 2024 as tree items, each ticked only by the checkbox "Press SPACE to toggle" inside it. Ticking
     * a year shows the rows of that year; when every year listed is ticked, "(Select All)" shows ticked too.
     */
    private static final String DATE_TREE_GRID = ("""
  <div class="ag-root-wrapper">
    <div class="ag-header">%FILTER_HEADERS%</div>
    <div class="ag-center-cols-container"></div>
  </div>
  <div class="ag-filter" hidden></div>
  <script>
    const rows = [['Ada', '22/03/2024'], ['Alan', '05/01/2023'], ['Grace', '14/07/2024']];
    const years = ['2023', '2024'];
    let chosen = new Set(years);
    let searched = '';
    const year = (date) => date.slice(-4);
    const render = () => {
      document.querySelector('.ag-center-cols-container').innerHTML = rows
        .filter(([, created]) => chosen.has(year(created)))
        .map(([name, created], i) => '<div class="ag-row" row-index="' + i + '"><div class="ag-cell" col-id="name">' +
          name + '</div><div class="ag-cell" col-id="created">' + created + '</div></div>')
        .join('');
    };
    const popup = document.querySelector('.ag-filter');
    const item = (data, text, on) => '<div role="treeitem" ' + data + ' aria-label="' + text + ' Filter Value"><span>' +
      text + '</span><input type="checkbox" aria-label="Press SPACE to toggle"' + (on ? ' checked' : '') + '></div>';
    const draw = () => {
      const listed = years.filter((y) => y.includes(searched));
      popup.querySelector('.list').innerHTML = '<div role="tree">' +
        item('data-all="yes"', '(Select All)', listed.every((y) => chosen.has(y))) +
        listed.map((y) => item('data-v="' + y + '"', y, chosen.has(y))).join('') + '</div>';
    };
    document.querySelector('[col-id=created] .ag-header-cell-filter-button').addEventListener('click', () => {
      searched = '';
      popup.innerHTML = '<div class="ag-mini-filter"><input placeholder="Search..."></div><div class="list"></div>';
      popup.querySelector('.ag-mini-filter input').oninput = (e) => { searched = e.target.value; draw(); };
      popup.onchange = (e) => {
        const target = e.target.closest('[data-v], [data-all]');
        if (!target) return;
        const listed = years.filter((y) => y.includes(searched));
        for (const y of target.dataset.all ? listed : [target.dataset.v]) {
          if (e.target.checked) chosen.add(y); else chosen.delete(y);
        }
        draw();
        render();
      };
      draw();
      popup.hidden = false;
    });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') popup.hidden = true; });
    render();
  </script>""").replace("%FILTER_HEADERS%", filterHeaders("Name", "Created"));

    /**
     * A grid whose filter lists 42 values, "Item" the last, and draws only the six in view. SEARCH: it has a search
     * box. TYPING: typing in it filters the grid at once by every value holding the text, ticking them all.
     */
    private static final String LONG_FILTER_GRID = ("""
  <div class="ag-root-wrapper">
    <div class="ag-header">%FILTER_HEADERS%</div>
    <div class="ag-center-cols-container"></div>
  </div>
  <div class="ag-filter" hidden></div>
  <script>
    const values = [...Array(40).keys()].map((i) => 'Item-' + (i + 1)).concat('ItemX', 'Item');
    let chosen = new Set(values);
    let searched = '';
    const listed = () => values.filter((v) => v.includes(searched));
    const render = () => {
      document.querySelector('.ag-center-cols-container').innerHTML = values.filter((v) => chosen.has(v))
        .map((v, i) => '<div class="ag-row" row-index="' + i + '"><div class="ag-cell" col-id="code">' + v + '</div></div>')
        .join('');
    };
    const popup = document.querySelector('.ag-filter');
    const draw = () => {
      const list = popup.querySelector('.list');
      const items = ['(Select All)', ...listed()];
      const first = Math.floor(list.scrollTop / 24);
      list.firstElementChild.style.height = items.length * 24 + 'px';
      list.firstElementChild.innerHTML = items.slice(first, first + 6).map((v, i) =>
        '<label style="position: absolute; height: 24px; top: ' + (first + i) * 24 + 'px"><input type="checkbox" data-v="' +
        v + '">' + v + '</label>').join('');
      for (const box of popup.querySelectorAll('input[type=checkbox]')) {
        const ticked = listed().filter((v) => chosen.has(v)).length;
        const all = box.dataset.v === '(Select All)';
        box.checked = all ? ticked === listed().length : chosen.has(box.dataset.v);
        box.indeterminate = all && ticked > 0 && ticked < listed().length;
      }
    };
    document.querySelector('.ag-header-cell-filter-button').addEventListener('click', () => {
      searched = '';
      popup.innerHTML = (SEARCH ? '<div class="ag-mini-filter"><input placeholder="Search..."></div>' : '') +
        '<div class="list" style="height: 120px; overflow-y: auto"><div style="position: relative"></div></div>';
      popup.querySelector('.list').onscroll = draw;
      popup.oninput = (e) => {
        if (e.target.type === 'checkbox') return;
        searched = e.target.value;
        setTimeout(() => {
          if (TYPING) chosen = new Set(listed());
          popup.querySelector('.list').scrollTop = 0;
          draw();
          render();
        }, 100);
      };
      popup.onchange = (e) => {
        if (e.target.type !== 'checkbox') return;
        for (const v of e.target.dataset.v === '(Select All)' ? listed() : [e.target.dataset.v]) {
          if (e.target.checked) chosen.add(v); else chosen.delete(v);
        }
        draw();
        render();
      };
      popup.hidden = false;
      draw();
    });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') popup.hidden = true; });
    render();
  </script>""").replace("%FILTER_HEADERS%", filterHeaders("Code"));

    /**
     * A grid filtered in its side panel, as AG Grid builds it: a Filters button, a collapsed group per column, and in
     * each a search box, a list of options with a checkbox inside, and a Clear button that, as in AG Grid 34, ticks the
     * values but leaves the grid filtered. Code has a text filter instead: OPERATORS, a box the grid follows after
     * 500 ms, hidden for Blank, and Clear. While the panel is open the grid does not show its Name column, as a grid
     * too narrow for it.
     */
    private static final String PANEL_GRID = """
  <style>.ag-hidden { display: none; }</style>
  <div class="ag-root-wrapper">
    <div class="ag-header"></div>
    <div class="ag-center-cols-container"></div>
    <div class="ag-side-bar">
      <div class="ag-side-buttons">
        <button class="ag-side-button-button" aria-expanded="false"><span class="ag-side-button-label">Columns</span></button>
        <button class="ag-side-button-button" id="filters" aria-expanded="false"><span class="ag-side-button-label">Filters</span></button>
      </div>
      <div class="ag-filter-toolpanel ag-hidden"></div>
    </div>
  </div>
  <script>
    const rows = [['Item', 'Open', 'C1'], ['ItemX', 'Closed', 'C10'], ['Item-2', 'Open', 'C2']];
    const headers = ['Name', 'Status', 'Code'];
    let text = { operator: 'Contains', value: '' };
    const valuesOf = (c) => [...new Set(rows.map((r) => r[c]))];
    const chosen = headers.map((h, c) => new Set(valuesOf(c)));
    const button = document.querySelector('#filters');
    const panel = document.querySelector('.ag-filter-toolpanel');
    const render = () => {
      const columns = [0, 1, 2].filter((c) => c !== 0 || button.getAttribute('aria-expanded') !== 'true');
      document.querySelector('.ag-header').innerHTML = columns.map((c) => '<div class="ag-header-cell" col-id="' + c +
        '"><span class="ag-header-cell-text">' + headers[c] + '</span></div>').join('');
      document.querySelector('.ag-center-cols-container').innerHTML = rows
        .filter((r) => r.every((v, c) => chosen[c].has(v)) && (!text.value ||
          (text.operator === 'Equals' ? r[2] === text.value : r[2].includes(text.value))))
        .map((r, i) => '<div class="ag-row" row-index="' + i + '">' + columns.map((c) =>
          '<div class="ag-cell" col-id="' + c + '">' + r[c] + '</div>').join('') + '</div>').join('');
    };
    button.onclick = () => {
      const open = button.getAttribute('aria-expanded') !== 'true';
      button.setAttribute('aria-expanded', open);
      panel.classList.toggle('ag-hidden', !open);
      render();
    };
    headers.forEach((header, c) => {
      const group = document.createElement('div');
      group.className = 'ag-group ag-filter-toolpanel-group';
      group.innerHTML = '<div class="ag-group-title-bar" aria-expanded="false">' +
        '<span class="ag-group-title-bar-icon ag-hidden">v</span><span class="ag-group-title-bar-icon">&gt;</span>' +
        '<span class="ag-group-title">' + header + '</span></div>' +
        '<form class="ag-filter ag-hidden">' + (header === 'Code'
          ? '<div class="ag-filter-select"><div role="combobox">Blank</div></div>' +
            '<div class="ag-filter-from ag-hidden"><input placeholder="Filter..."></div>'
          : '<div class="ag-mini-filter"><input placeholder="Search..."></div><div class="list" role="listbox"></div>') +
        '<div class="ag-filter-apply-panel">' +
        '<button type="button" data-ref="clearFilterButton">Clear</button></div></form>';
      panel.appendChild(group);
      const title = group.querySelector('.ag-group-title-bar');
      const search = group.querySelector('.ag-mini-filter input');
      const listed = () => valuesOf(c).filter((v) => v.includes(search.value));
      const draw = () => {
        const option = (text, on) => '<div role="option" aria-checked="' + on + '"><div>' + text +
          '</div><input type="checkbox" data-v="' + text + '"' + (on ? ' checked' : '') + '></div>';
        group.querySelector('.list').innerHTML = listed().length === 0 ? '' : option('(Select All)', listed().every((v) => chosen[c].has(v))) +
          listed().map((v) => option(v, chosen[c].has(v))).join('');
      };
      for (const icon of group.querySelectorAll('.ag-group-title-bar-icon')) {
        icon.onclick = () => {
          title.setAttribute('aria-expanded', title.getAttribute('aria-expanded') !== 'true');
          for (const e of group.querySelectorAll('.ag-group-title-bar-icon, form')) e.classList.toggle('ag-hidden');
        };
      }
      if (header === 'Code') {
        const operator = group.querySelector('[role=combobox]');
        const from = group.querySelector('.ag-filter-from');
        const box = from.querySelector('input');
        const choose = (name) => { operator.textContent = name; from.classList.toggle('ag-hidden', name === 'Blank'); };
        operator.onclick = () => {
          const list = document.createElement('div');
          list.className = 'ag-select-list';
          list.innerHTML = OPERATORS.map((o) => '<div role="option"><span>' + o + '</span></div>').join('');
          list.onclick = (e) => { choose(e.target.textContent); list.remove(); };
          document.addEventListener('keydown', (e) => { if (e.key === 'Escape') list.remove(); }, { once: true });
          document.body.appendChild(list);
        };
        box.oninput = () => setTimeout(() => {
          text = { operator: operator.textContent, value: box.value };
          render();
        }, 500);
        group.querySelector('button').onclick = () => { choose('Contains'); box.value = ''; };
        return;
      }
      search.oninput = draw;
      group.onchange = (e) => {
        if (e.target.type !== 'checkbox') return;
        for (const v of e.target.dataset.v === '(Select All)' ? listed() : [e.target.dataset.v]) {
          if (e.target.checked) chosen[c].add(v); else chosen[c].delete(v);
        }
        draw();
        render();
      };
      group.querySelector('button').onclick = () => {
        search.value = '';
        chosen[c] = new Set(valuesOf(c));
        draw();
      };
      draw();
    });
    render();
  </script>""".replace("OPERATORS", "['Contains', 'Equals', 'Blank']");

    /** Returns header cells with a filter button each, for the filter grids above. */
    private static String filterHeaders(String... headers) {
        return Stream.of(headers).map(h -> "<div class=\"ag-header-cell\" col-id=\"" + h.toLowerCase()
                + "\"><span class=\"ag-header-cell-text\">" + h + "</span>"
                + "<button class=\"ag-header-cell-filter-button\">F</button></div>").collect(Collectors.joining());
    }

    /**
     * A sortable grid: a click on a header label goes none, ascending, descending, none, sets aria-sort, and moves
     * the rows by their row-index only, leaving the row elements where they are, as AG Grid does.
     */
    private static final String SORTABLE_GRID = ("""
  <div class="ag-root-wrapper">
    <div class="ag-header">%SORT_HEADERS%</div>
    <div class="ag-center-cols-container"></div>
  </div>
  <script>
    const data = [
      { id: '10', created: '05/01/2026', name: 'grace', code: 'C3:55' },
      { id: '2', created: '31/12/2025', name: 'Ada', code: 'A1:21' },
      { id: '1,250', created: '20/01/2026', name: 'Émile', code: 'A1:3' },
      { id: '7', created: '02/03/2026', name: 'alan', code: 'C10:1' },
    ];
    const container = document.querySelector('.ag-center-cols-container');
    const rows = data.map((d, i) => {
      const row = document.createElement('div');
      row.className = 'ag-row';
      row.setAttribute('row-index', String(i));
      row.innerHTML = Object.entries(d).map(([k, v]) => '<div class="ag-cell" col-id="' + k + '">' + v + '</div>').join('');
      container.appendChild(row);
      return { row, d };
    });
    const numeric = (v) => Number(v.replace(/,/g, ''));
    const date = (v) => { const [dd, mm, yy] = v.split('/'); return yy + mm + dd; };
    const natural = new Intl.Collator('en', { numeric: true, sensitivity: 'base' });
    const compare = {
      id: (a, b) => numeric(a) - numeric(b),
      created: (a, b) => date(a).localeCompare(date(b)),
      name: (a, b) => a.localeCompare(b, 'en', { sensitivity: 'base' }),
      code: (a, b) => natural.compare(a, b),
    };
    const next = { none: 'ascending', ascending: 'descending', descending: 'none' };
    for (const cell of document.querySelectorAll('.ag-header-cell')) {
      cell.querySelector('.ag-header-cell-label').addEventListener('click', () => {
        const key = cell.getAttribute('col-id');
        const state = next[cell.getAttribute('aria-sort')];
        for (const other of document.querySelectorAll('.ag-header-cell')) other.setAttribute('aria-sort', 'none');
        cell.setAttribute('aria-sort', state);
        const order = [...rows];
        if (state !== 'none') order.sort((a, b) => (state === 'ascending' ? 1 : -1) * compare[key](a.d[key], b.d[key]));
        order.forEach((r, position) => r.row.setAttribute('row-index', String(position))); // elements stay in place
      });
    }
  </script>""").replace("%SORT_HEADERS%",
            Stream.of("Id", "Created", "Name", "Code").map(h -> "<div class=\"ag-header-cell\" col-id=\"" + h.toLowerCase()
                    + "\" aria-sort=\"none\"><span class=\"ag-header-cell-label\"><span class=\"ag-header-cell-text\">"
                    + h + "</span></span></div>").collect(Collectors.joining()));

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private Healer healer;

    @BeforeClass
    public void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @BeforeMethod
    public void openPage() {
        page = browser.newPage();
        healer = new Healer(FingerprintStore.separate("target/healing/grid-test-fingerprints.json"));
    }

    @AfterMethod(alwaysRun = true)
    public void closePage() {
        page.close();
    }

    @AfterClass(alwaysRun = true)
    public void stopBrowser() {
        browser.close();
        playwright.close();
    }

    private AgGrid agGrid(String html) {
        page.setContent(html);
        return new AgGrid(page, healer).waitUntilLoaded();
    }

    private static Map<String, String> map(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) map.put(keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }

    private static Map<String, Kind> kinds(Object... keysAndKinds) {
        Map<String, Kind> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndKinds.length; i += 2) map.put((String) keysAndKinds[i], (Kind) keysAndKinds[i + 1]);
        return map;
    }

    @Test
    public void columnsShownOrEveryMissingOneNamedOnce() {
        AgGridColumns columns = agGrid(AG_GRID).columns();
        columns.verifyVisible(List.of("Name", "Email"));
        AssertionError e = expectThrows(AssertionError.class, () -> columns.verifyVisible(List.of("Name", "Phone")));
        assertTrue(e.getMessage().contains("1 of the 2 columns are not shown in the grid: [Phone]"), e.getMessage());
    }

    @Test
    public void resizesAColumnByDraggingItsHandle() {
        AgGridColumns columns = agGrid(AG_GRID).columns();
        assertEquals(columns.width("Name"), 100.0);
        double[] widths = columns.resize("Name", 40, null, null);
        assertEquals(widths[0], 100.0);
        assertEquals(widths[1], 140.0, 1.0);
        AssertionError e = expectThrows(AssertionError.class, () -> columns.resize("Email", 40, null, null));
        assertTrue(e.getMessage().contains("The column 'Email' of the grid has no resize handle: is it resizable?"),
                e.getMessage());
    }

    @Test
    public void aColumnWithAMaxWidthOrMinWidthStopsThere() {
        AgGridColumns columns = agGrid(AG_GRID).columns();
        assertEquals(columns.resize("Name", 200, null, 250.0)[1], 250.0, 1.0);
        assertEquals(columns.verifyMaxWidth("Name", 250)[1], 250.0, 1.0);
        assertEquals(columns.verifyMinWidth("Name", 60)[1], 60.0, 1.0);
        // a wrong limit: the column stops at 60, not 80
        page.setContent(AG_GRID);
        AssertionError wrongLimit = expectThrows(AssertionError.class, () -> columns.verifyMinWidth("Name", 80));
        assertTrue(wrongLimit.getMessage().contains("should be 80 px wide (100 px resized by -70, kept within minWidth"
                + " 80 px), but is 60 px: is the limit right?"), wrongLimit.getMessage());
        // without the limit only the direction is checked: stopped at 250, it is still wider, so it passes
        page.setContent(AG_GRID);
        double[] stopped = columns.resize("Name", 200, null, null);
        assertEquals(stopped[0], 100.0);
        assertEquals(stopped[1], 250.0, 1.0);
        // but a column already at its maxWidth cannot get wider
        AssertionError atMax = expectThrows(AssertionError.class, () -> columns.resize("Name", 20, null, null));
        assertTrue(atMax.getMessage().contains("should be wider than 250 px after resizing it by 20 px, but is 250 px:"
                + " is it already at its maxWidth"), atMax.getMessage());
        IllegalArgumentException zero = expectThrows(IllegalArgumentException.class,
                () -> columns.resize("Name", 0, null, null));
        assertTrue(zero.getMessage().contains("0 leaves it as it is"), zero.getMessage());
    }

    @Test
    public void aResizeWithoutLimitsChecksOnlyTheDirection() {
        AgGridColumns columns = agGrid(AG_GRID).columns();
        assertEquals(columns.resize("Name", -30, null, null)[1], 70.0, 1.0);
        // 70 - 30 stops at the minWidth 60: still narrower than 70, so it passes
        assertEquals(columns.resize("Name", -30, null, null)[1], 60.0, 1.0);
        AssertionError atMin = expectThrows(AssertionError.class, () -> columns.resize("Name", -10, null, null));
        assertTrue(atMin.getMessage().contains("should be narrower than 60 px after resizing it by -10 px, but is 60 px:"
                + " is it already at its minWidth"), atMin.getMessage());
    }

    @Test
    public void resizesSeveralColumnsAndNamesEveryOneThatFailed() {
        AgGridColumns columns = agGrid(AG_GRID).columns();
        Map<String, double[]> widths = columns.resize(Map.of("Name", 40));
        assertEquals(widths.get("Name")[0], 100.0);
        assertEquals(widths.get("Name")[1], 140.0, 1.0);
        Map<String, Integer> three = new LinkedHashMap<>();
        three.put("Name", -10);
        three.put("Email", 40);
        three.put("Phone", 10);
        AssertionError e = expectThrows(AssertionError.class, () -> columns.resize(three));
        assertTrue(e.getMessage().startsWith("2 of the 3 columns of the grid were not resized:\n- The column 'Email' of"
                + " the grid has no resize handle"), e.getMessage());
        // the column that could be resized still was
        assertEquals(columns.width("Name"), 130.0, 1.0);
    }

    @Test
    public void sortsEachKindOfColumnBothWaysReadInRowIndexOrder() {
        AgGrid grid = agGrid(SORTABLE_GRID);
        grid.sorting().verify(List.of("Id", "Created", "Name", "Code"));
        grid.sorting().sort("Code", Direction.ASC, null, null);
        // the row elements never moved: the order comes from row-index
        assertEquals(grid.columnValues("Code"), List.of("A1:3", "A1:21", "C3:55", "C10:1"));
        grid.sorting().verify(kinds("Id", Kind.NUMBER, "Created", Kind.DATE, "Name", Kind.TEXT,
                "Code", Kind.NATURAL), null);
        grid.sorting().sort("Code", Direction.DESC, null, null);
        grid.sorting().verifySorted("Code", Direction.DESC, null, null);
        assertEquals(grid.columnValues("Code"), List.of("C10:1", "C3:55", "A1:21", "A1:3"));
    }

    @Test
    public void aWrongKindOrAnUnsortedColumnFailsNamingTheValues() {
        AgGridSorting sorting = agGrid(SORTABLE_GRID).sorting();
        sorting.sort("Code", Direction.ASC, null, null);
        // as plain text, A1:21 comes before A1:3 ("2" before "3")
        AssertionError asText = expectThrows(AssertionError.class,
                () -> sorting.verifySorted("Code", Direction.ASC, Kind.TEXT, null));
        assertEquals(asText.getMessage(), "the column 'Code' of the grid is not sorted ascending (as texts): value 1"
                + " \"A1:3\" comes before \"A1:21\"\n"
                + "Every value shown, top to bottom:\n"
                + "  1. \"A1:3\"   <- out of order\n"
                + "  2. \"A1:21\"   <- out of order\n"
                + "  3. \"C3:55\"\n"
                + "  4. \"C10:1\"");
        AssertionError unsorted = expectThrows(AssertionError.class,
                () -> sorting.verifySorted("Name", Direction.ASC, null, null));
        assertTrue(unsorted.getMessage().contains("is not sorted ascending"), unsorted.getMessage());
        sorting.sort("Code", Direction.DESC, null, null);
        AssertionError listed = expectThrows(AssertionError.class,
                () -> sorting.verify(kinds("Code", Kind.TEXT), null));
        assertTrue(listed.getMessage().matches("(?s).*- Code ascending: [^\n]+\n  Every value shown, top to bottom:\n"
                + "    1\\. \"A1:3\"   <- out of order\n.*"), listed.getMessage());
        AssertionError notADate = expectThrows(AssertionError.class,
                () -> sorting.verify(kinds("Id", Kind.DATE), null));
        assertTrue(notADate.getMessage().matches("(?s)Sorting failed in 2 of 2 checks of the grid:\n- Id ascending: .*"
                + "is not a date.*\n- Id descending: .*"), notADate.getMessage());
    }

    @Test
    public void clicksAColumnsFilterButton() {
        AgGridFilters filters = agGrid(AG_GRID).filters();
        filters.button("Name").click();
        assertThat(page.locator("[col-id='name'] .ag-header-cell-filter-button")).hasAttribute("data-clicked", "yes");
        assertThat(filters.button("Email")).isVisible();
    }

    @Test
    public void filtersEachColumnByAValueChecksItAndClearsTheFilter() {
        AgGrid grid = agGrid(FILTER_GRID);
        grid.filters().verify(map("Time", "21:01", "Count", "251"));
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
        assertThat(page.locator(".ag-filter")).isHidden();

        // a value with no checkbox, and a filter that does not filter: both named, once
        page.evaluate("() => { window.broken = true; }");
        AssertionError e = expectThrows(AssertionError.class,
                () -> grid.filters().verify(map("Time", "23:59", "Count", "251")));
        assertEquals(e.getMessage(), "Filtering failed in 2 of 2 columns of the grid:\n"
                + "- Time = \"23:59\": the filter of the column 'Time' of the grid has no value '23:59'; it shows:"
                + " \"21:01\", \"09:15\"\n"
                + "- Count = \"251\": the column 'Count' of the grid shows other values after filtering by \"251\":"
                + " \"300\" (1 of 3 rows)");
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
    }

    @Test
    public void aFilterWithSelectAllIsUntickedFirstThenAllTickedAgain() {
        AgGrid grid = agGrid(SELECT_ALL_GRID);
        grid.filters().verify(map("Time", "21:01", "Count", "251"));
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));

        // part ticked when the check starts, and a value the list shows only when searched for
        grid.filters().button("Time").click();
        assertThat(page.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("09:15").setExact(true))).isHidden();
        page.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("21:01").setExact(true)).click();
        page.keyboard().press("Escape");
        assertEquals(grid.columnValues("Name"), List.of("Alan"));
        grid.filters().verify("Time", "09:15");
        assertEquals(grid.columnValues("Name"), List.of("Alan"));
        grid.filters().reset("Time");
        // the search box emptied, every value ticked again
        grid.filters().button("Time").click();
        assertThat(page.locator(".ag-mini-filter input")).hasValue("");
        page.keyboard().press("Escape");
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));

        page.evaluate("() => { window.broken = true; }");
        AssertionError missing = expectThrows(AssertionError.class, () -> grid.filters().verify("Time", "23:59"));
        assertTrue(missing.getMessage().contains("the filter of the column 'Time' of the grid has no value '23:59'"
                + " after searching for it; it shows: \"(Select All)\""), missing.getMessage());
        grid.filters().reset("Time");
        AssertionError notFiltered = expectThrows(AssertionError.class, () -> grid.filters().verify("Count", "300"));
        assertTrue(notFiltered.getMessage().contains("the column 'Count' of the grid shows other values after filtering"
                + " by \"300\": \"251\" (2 of 3 rows)"), notFiltered.getMessage());
    }

    @Test
    public void aStalePopupOrValuesOutsideFilterPopupStillFindTheOpenFilter() {
        AgGrid grid = agGrid(SELECT_ALL_GRID);
        page.evaluate("() => document.body.insertAdjacentHTML('afterbegin',"
                + " '<div class=\"ag-filter\"><label><input type=\"checkbox\">Stale</label></div>')");
        grid.filters().verify(map("Time", "21:01", "Count", "251"));
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));

        // the popup without the .ag-filter class: looked for on the whole window
        page.evaluate("() => document.querySelectorAll('.ag-filter').forEach(e => e.classList.replace('ag-filter', 'ag-menu'))");
        grid.filters().verify("Time", "09:15");
        assertEquals(grid.columnValues("Name"), List.of("Alan"));
        grid.filters().reset("Time");
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
    }

    @DataProvider
    public Object[][] longFilters() {
        return new Object[][] {{true, true}, {true, false}, {false, false}};
    }

    @Test(dataProvider = "longFilters")
    public void aLongFilterTicksOnlyTheWholeValueAlsoAtTheEndOfItsList(boolean search, boolean typing) {
        AgGrid grid = agGrid(LONG_FILTER_GRID.replace("SEARCH", String.valueOf(search))
                .replace("TYPING", String.valueOf(typing)));
        grid.filters().verify("Code", "Item");
        assertEquals(grid.columnValues("Code"), List.of("Item"));
        grid.filters().verify("Code", "Item-2");
        assertEquals(grid.columnValues("Code"), List.of("Item-2"));
        grid.filters().reset("Code");
        assertEquals(grid.columnValues("Code").size(), 42);
    }

    @Test
    public void aFilterThatFiltersWhileTypingTicksTheWholeValueAndNotTheLongerOnes() {
        String values = "[...Array(40).keys()].map((i) => 'Item-' + (i + 1)).concat('ItemX', 'Item')";
        assertTrue(LONG_FILTER_GRID.contains(values));
        // the search for "Item" shows it at once, and finds the others too; the one for "ItemX" finds only that
        AgGrid grid = agGrid(LONG_FILTER_GRID.replace(values, "['A', 'B', 'C', 'D', 'E', 'F', 'Item', 'ItemX', 'I-Item', 'Item30']")
                .replace("SEARCH", "true").replace("TYPING", "true"));
        grid.filters().verify("Code", "ItemX");
        assertEquals(grid.columnValues("Code"), List.of("ItemX"));
        grid.filters().verify("Code", "Item");
        assertEquals(grid.columnValues("Code"), List.of("Item"));
    }

    @Test
    public void aVerifiedFilterStaysOnUntilReset() {
        for (String html : List.of(FILTER_GRID, SELECT_ALL_GRID, TREE_GRID, TREE_CHECKBOX_GRID)) {
            page.navigate("about:blank");
            AgGrid grid = agGrid(html);
            grid.filters().verify("Time", "21:01");
            assertThat(page.locator(".ag-filter")).isHidden();
            assertEquals(grid.columnValues("Name"), List.of("Ada", "Grace"));
            // another column's filter comes on top; another value of the same column replaces the first
            grid.filters().verify("Count", "300");
            assertEquals(grid.columnValues("Name"), List.of("Grace"));
            grid.filters().reset("Count").verify("Time", "09:15");
            assertEquals(grid.columnValues("Name"), List.of("Alan"));
            grid.filters().reset("Time");
            assertThat(page.locator(".ag-filter")).isHidden();
            assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
        }
    }

    @Test
    public void aGridWithAFiltersSidePanelIsFilteredThereAndThePanelClosed() {
        AgGrid grid = agGrid(PANEL_GRID);
        grid.filters().verify("Name", "Item");
        assertThat(page.locator(".ag-filter-toolpanel")).isHidden();
        assertEquals(grid.columnValues("Name"), List.of("Item"));
        grid.filters().reset("Name");
        assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));

        grid.filters().verify(map("Name", "ItemX", "Status", "Open"));
        assertThat(page.locator(".ag-filter-toolpanel")).isHidden();
        assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));

        // the step "I click the filter button of grid column": opens the panel and the column in it
        grid.filters().button("Status").click();
        assertThat(page.getByPlaceholder("Search...").locator("visible=true")).hasCount(1);
        grid.filters().verify("Status", "Closed");
        assertEquals(grid.columnValues("Name"), List.of("ItemX"));
    }

    @Test
    public void aSidePanelDrawnAfterTheGridIsWaitedFor() {
        page.setContent(PANEL_GRID);
        page.evaluate("""
                () => {
                  const bar = document.querySelector('.ag-side-bar');
                  const grid = bar.parentElement;
                  bar.remove();
                  setTimeout(() => grid.appendChild(bar), 1500);
                }""");
        AgGrid grid = new AgGrid(page, healer, "Status");
        grid.filters().verify("Status", "Closed");
        assertEquals(grid.columnValues("Name"), List.of("ItemX"));
    }

    @Test
    public void aGridStillLoadingIsWaitedForAndNamedIfItNeverLoads() {
        page.setContent(PANEL_GRID);
        String cover = """
                ms => {
                  const overlay = document.createElement('div');
                  overlay.className = 'ag-overlay-loading-wrapper';
                  overlay.style = 'position: fixed; inset: 0';
                  overlay.textContent = 'Loading...';
                  document.querySelector('.ag-root-wrapper').appendChild(overlay);
                  if (ms > 0) setTimeout(() => overlay.remove(), ms);
                }""";
        AgGrid grid = new AgGrid(page, healer, "Status");
        page.evaluate(cover, 1500);
        grid.filters().verify("Status", "Closed");
        page.evaluate(cover, 0);
        AssertionError loading = expectThrows(AssertionError.class, () -> grid.filters().verify("Status", "Open"));
        assertTrue(loading.getMessage().startsWith("Cannot filter the column 'Status': the grid with the column 'Status'"
                + " was still loading after"), loading.getMessage());
    }

    @Test
    public void aGridWithNeitherKindOfFilterButtonFailsNamingWhatItsSideBarHas() {
        AgGrid grid = agGrid(PANEL_GRID.replace(">Filters<", ">Search<"));
        AssertionError none = expectThrows(AssertionError.class, () -> grid.filters().verify("Status", "Closed"));
        assertTrue(none.getMessage().contains("The column 'Status' of the grid has no filter button after"), none.getMessage());
        assertTrue(none.getMessage().contains("its buttons: [Columns, Search]"), none.getMessage());
    }

    /** A grid picked by a column or a container has a longer locator, which once took the driver's whole memory. */
    @Test(timeOut = 60_000)
    public void aGridPickedByColumnOrContainerIsFilteredWithoutExhaustingTheDriver() {
        page.setContent(PANEL_GRID);
        for (AgGrid grid : List.of(new AgGrid(page, healer, "Status"),
                new AgGrid(page, healer, page.locator("body"), "body"))) {
            grid.waitUntilLoaded().filters().verify("Status", "Closed").reset("Status").verify("Code", "C1").reset("Code");
            assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));
        }
    }

    @Test
    public void aValueWithQuotesBackslashesOrHighlightedPartsIsFoundByItsWholeText() {
        AgGrid grid = agGrid(PANEL_GRID.replace("['Item-2', 'Open', 'C2']", "['A \"b\" \\\\ (c)\\'s', 'I_MAX_I', 'C2']")
                .replace("'\"><div>' + text +", "'\"><div>' + text.replace('I_MAX', '<b>I_MAX</b>') +")
                .replace("data-v=\"' + text + '\"'", "data-v=\"' + text.replaceAll('\"', '&quot;') + '\"'"));
        grid.filters().verify("Name", "A \"b\" \\ (c)'s").verify("Status", "I_MAX_I");
        assertEquals(grid.columnValues("Code"), List.of("C2"));
    }

    @Test
    public void aWindowClosedWhileFilteringIsReportedWhereItHappenedNotWhenClosingTheFilter() {
        AgGrid grid = agGrid(PANEL_GRID);
        page.evaluate("() => document.addEventListener('change', () => console.log('ticked'))");
        page.onConsoleMessage(message -> page.close());
        PlaywrightException closed = expectThrows(PlaywrightException.class, () -> grid.filters().verify("Name", "Item"));
        List<String> methods = Stream.of(closed.getStackTrace()).map(StackTraceElement::getMethodName).toList();
        assertTrue(methods.contains("tickOnly") && !methods.contains("closeFilter"), methods.toString());
    }

    @Test
    public void aTextFilterIsClearedSetToEqualsAndTyped() {
        AgGrid grid = agGrid(PANEL_GRID);
        // its operator is Blank at first, without a box to type in, until Clear
        grid.filters().verify("Code", "C1");
        assertThat(page.locator(".ag-filter-toolpanel")).isHidden();
        assertEquals(grid.columnValues("Name"), List.of("Item"));
        grid.filters().verify("Code", "C10");
        assertEquals(grid.columnValues("Name"), List.of("ItemX"));
        grid.filters().reset("Code");
        assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));
        // both kinds in one step
        grid.filters().verify(map("Code", "C2", "Status", "Closed"));
        assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));
        AssertionError missing = expectThrows(AssertionError.class, () -> grid.filters().verify("Code", "C3"));
        assertTrue(missing.getMessage().contains("the column 'Code' of the grid shows no rows after filtering by \"C3\""),
                missing.getMessage());
    }

    @Test
    public void aTextFilterWithoutEqualsKeepsItsOperatorAndCellsContainTheValue() {
        AgGrid grid = agGrid(PANEL_GRID.replace("'Equals', 'Blank'", "'Blank'"));
        grid.filters().verify("Code", "C1");
        assertEquals(grid.columnValues("Code"), List.of("C1", "C10"));
    }

    @Test
    public void aMissingValueOrColumnInTheSidePanelFailsAndThePanelIsClosed() {
        AgGrid grid = agGrid(PANEL_GRID);
        AssertionError value = expectThrows(AssertionError.class, () -> grid.filters().verify("Status", "Other"));
        assertTrue(value.getMessage().contains("the filter of the column 'Status' of the grid has no value 'Other'"
                + " after searching for it"), value.getMessage());
        assertThat(page.locator(".ag-filter-toolpanel")).isHidden();
        // the search that found nothing is still in the box: the next filter empties it
        grid.filters().reset("Status");
        assertEquals(grid.columnValues("Name"), List.of("Item", "ItemX", "Item-2"));
        AssertionError column = expectThrows(AssertionError.class, () -> grid.filters().verify("Phone", "1"));
        assertTrue(column.getMessage().contains("the column 'Phone' in the Filters side panel of the grid is not shown"),
                column.getMessage());
        assertThat(page.locator(".ag-filter-toolpanel")).isHidden();
    }

    @Test
    public void aTreeListFilterHasTreeItemsFoundByTheirTextTickedByAClick() {
        AgGrid grid = agGrid(TREE_GRID);
        assertThat(page.getByRole(AriaRole.CHECKBOX)).hasCount(0);
        grid.filters().verify(map("Time", "09:15", "Count", "251"));
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
        grid.filters().button("Time").click();
        assertThat(page.getByRole(AriaRole.TREEITEM, new Page.GetByRoleOptions().setName("(Select All)")))
                .hasAttribute("aria-checked", "true");
        page.keyboard().press("Escape");
        // a missing value: the filter's values named by their text, without "Filter Value"
        AssertionError missing = expectThrows(AssertionError.class, () -> grid.filters().verify("Time", "23:59"));
        assertTrue(missing.getMessage().contains("the filter of the column 'Time' of the grid has no value '23:59'"
                + " after searching for it; it shows: \"(Select All)\""), missing.getMessage());
    }

    @Test
    public void aTreeListFilterAsAgGridHasTheCheckboxInsideEachTreeItemClicked() {
        AgGrid grid = agGrid(TREE_CHECKBOX_GRID);
        grid.filters().verify(map("Time", "09:15", "Count", "251"));
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
        // put back: (Select All) ticked again
        grid.filters().button("Time").click();
        assertThat(page.getByRole(AriaRole.TREEITEM, new Page.GetByRoleOptions().setName("(Select All) Filter Value"))
                .getByLabel("Press SPACE to toggle")).isChecked();
        page.keyboard().press("Escape");
    }

    @Test
    public void aDateTreeListFilterTicksAYearEachCellHoldsTheYear() {
        AgGrid grid = agGrid(DATE_TREE_GRID);
        // searched, 2024 is the only year listed: "(Select All)" shows ticked with it, and the cells are 22/03/2024
        grid.filters().verify("Created", "2024");
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Grace"));
        grid.filters().verify("Created", "2023");
        assertEquals(grid.columnValues("Name"), List.of("Alan"));
        grid.filters().reset("Created");
        assertEquals(grid.columnValues("Name"), List.of("Ada", "Alan", "Grace"));
        // a value is still a whole word: 202 is in no cell as one
        AssertionError partOfAWord = expectThrows(AssertionError.class,
                () -> grid.filters().verify("Created", "202"));
        assertTrue(partOfAWord.getMessage().contains("has no value '202'"), partOfAWord.getMessage());
    }
}
