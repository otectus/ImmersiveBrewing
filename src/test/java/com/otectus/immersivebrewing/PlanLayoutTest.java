package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.client.screen.PlanLayout;
import com.otectus.immersivebrewing.config.ClientConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure geometry regression tests for {@link PlanLayout} (§6.2, §9.4). */
class PlanLayoutTest {
    private static void assertClean(PlanLayout layout, PlanLayout.Page page, boolean problemOnly, int visibleRows, String label) {
        List<PlanLayout.Rect> widgets = layout.visibleWidgets(page, problemOnly, visibleRows);
        assertFalse(widgets.isEmpty(), label + ": expected at least Back widget");
        PlanLayout.Rect panel = new PlanLayout.Rect(layout.px, layout.py, layout.pw, layout.ph);
        for (int i = 0; i < widgets.size(); i++) {
            PlanLayout.Rect a = widgets.get(i);
            assertFalse(a.isEmpty(), label + ": widget " + i + " empty");
            assertTrue(a.x() >= panel.x() && a.y() >= panel.y()
                            && a.right() <= panel.right() && a.bottom() <= panel.bottom(),
                    label + ": widget " + i + " " + a + " outside panel " + panel);
            assertTrue(a.x() >= 0 && a.y() >= 0 && a.right() <= layout.viewportW && a.bottom() <= layout.viewportH,
                    label + ": widget " + i + " " + a + " outside viewport");
            for (int j = i + 1; j < widgets.size(); j++) {
                PlanLayout.Rect b = widgets.get(j);
                assertFalse(a.overlaps(b), label + ": widget " + i + " " + a + " overlaps " + j + " " + b);
                boolean sameColumn = a.x() < b.right() && b.x() < a.right();
                if (sameColumn) {
                    int vGap = a.bottom() <= b.y() ? b.y() - a.bottom() : a.y() - b.bottom();
                    assertTrue(vGap >= 2, label + ": vertical gap " + vGap + " < 2 between " + a + " and " + b);
                }
            }
        }
        if (!layout.resizeNotice && !problemOnly && (!layout.compact || page == PlanLayout.Page.DETAIL)) {
            assertFalse(layout.detailArea.isEmpty(), label + ": detail area must be positive");
            for (PlanLayout.Rect w : widgets) {
                assertFalse(layout.detailArea.overlaps(w), label + ": detail area " + layout.detailArea + " overlaps " + w);
            }
        }
        if (!layout.resizeNotice && !problemOnly && (!layout.compact || page == PlanLayout.Page.LIST)) {
            int listBottom = layout.listTopY + layout.rows * PlanLayout.ROW;
            assertTrue(listBottom <= layout.pageLabelY,
                    label + ": rows bottom " + listBottom + " intrudes on pageLabelY " + layout.pageLabelY);
        }
    }

    @Test
    void preserves320x240CompactBaseline() {
        PlanLayout list = PlanLayout.compute(320, 240, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertFalse(list.resizeNotice);
        assertTrue(list.compact);
        assertFalse(list.settingsPageRequired);
        assertEquals(308, list.pw);
        assertEquals(228, list.ph);
        assertEquals(4, list.rows);
        assertEquals(60, list.listTopY - list.py);
        assertEquals(150, list.pageLabelY - list.py);
        assertEquals(162, list.carrierButton.y() - list.py);
        assertEquals(183, list.previousButton.y() - list.py);
        assertEquals(204, list.backButton.y() - list.py);
        assertClean(list, PlanLayout.Page.LIST, false, 0, "320x240 list zero");
        assertClean(list, PlanLayout.Page.LIST, false, 1, "320x240 list one");
        assertClean(list, PlanLayout.Page.LIST, false, 7, "320x240 list seven");

        PlanLayout detail = PlanLayout.compute(320, 240, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.DETAIL);
        assertEquals(20, detail.detailArea.y() - detail.py);
        assertEquals(136, detail.detailArea.bottom() - detail.py);
        assertEquals(140, detail.togglePageButton.y() - detail.py);
        assertEquals(161, detail.operationButton.y() - detail.py);
        assertEquals(182, detail.kitsButton.y() - detail.py);
        assertEquals(204, detail.backButton.y() - detail.py);
        assertClean(detail, PlanLayout.Page.DETAIL, false, 4, "320x240 detail");
        assertClean(list, PlanLayout.Page.LIST, true, 0, "320x240 problem-only");
    }

    @Test
    void preserves480x300WideAndThreshold479x299() {
        PlanLayout below = PlanLayout.compute(479, 299, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertTrue(below.compact, "AUTO below 480x300 stays compact");
        assertClean(below, PlanLayout.Page.LIST, false, 7, "479x299 AUTO list");
        assertClean(PlanLayout.compute(479, 299, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.DETAIL),
                PlanLayout.Page.DETAIL, false, 7, "479x299 AUTO detail");

        PlanLayout wide = PlanLayout.compute(480, 300, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertFalse(wide.compact);
        assertEquals(420, wide.pw);
        assertEquals(260, wide.ph);
        assertEquals(7, wide.rows);
        assertEquals(200, wide.listTopY + wide.rows * PlanLayout.ROW - wide.py);
        assertEquals(200, wide.pageLabelY - wide.py);
        assertClean(wide, PlanLayout.Page.LIST, false, 0, "480x300 wide zero");
        assertClean(wide, PlanLayout.Page.LIST, false, 1, "480x300 wide one");
        assertClean(wide, PlanLayout.Page.LIST, false, 7, "480x300 wide seven");

        PlanLayout ultrawide = PlanLayout.compute(2560, 1080, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertFalse(ultrawide.compact);
        assertEquals(420, ultrawide.pw);
        assertEquals(260, ultrawide.ph);
        assertClean(ultrawide, PlanLayout.Page.LIST, false, 7, "2560x1080 ultrawide");
    }

    @Test
    void panelHeight157Vs158TriggersSettingsPageWithoutIntrusion() {
        // Panel height = viewportH - 12: 170 -> ph=158 (1 row), 169 -> ph=157 (0 nominal rows -> settings page).
        PlanLayout at158 = PlanLayout.compute(320, 170, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertEquals(158, at158.ph);
        assertFalse(at158.settingsPageRequired);
        assertEquals(1, at158.rows);
        assertClean(at158, PlanLayout.Page.LIST, false, 1, "ph=158 list");
        assertClean(PlanLayout.compute(320, 170, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.DETAIL),
                PlanLayout.Page.DETAIL, false, 1, "ph=158 detail");

        PlanLayout at157List = PlanLayout.compute(320, 169, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertEquals(157, at157List.ph);
        assertTrue(at157List.settingsPageRequired);
        assertTrue(at157List.rows >= 1);
        assertClean(at157List, PlanLayout.Page.LIST, false, 5, "ph=157 list");

        PlanLayout at157Settings = PlanLayout.compute(320, 169, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.SETTINGS);
        assertClean(at157Settings, PlanLayout.Page.SETTINGS, false, 0, "ph=157 settings");

        PlanLayout at157Detail = PlanLayout.compute(320, 169, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.DETAIL);
        assertClean(at157Detail, PlanLayout.Page.DETAIL, false, 5, "ph=157 detail");
    }

    @Test
    void resizeNoticeAndForcedModesRespectBounds() {
        PlanLayout minOk = PlanLayout.compute(180, 120, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertFalse(minOk.resizeNotice);
        assertTrue(minOk.settingsPageRequired);
        assertClean(minOk, PlanLayout.Page.LIST, false, 4, "180x120 list");
        assertClean(PlanLayout.compute(180, 120, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.SETTINGS),
                PlanLayout.Page.SETTINGS, false, 0, "180x120 settings");
        assertClean(PlanLayout.compute(180, 120, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.DETAIL),
                PlanLayout.Page.DETAIL, false, 4, "180x120 detail");

        PlanLayout tooNarrow = PlanLayout.compute(179, 120, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertTrue(tooNarrow.resizeNotice);
        assertClean(tooNarrow, PlanLayout.Page.LIST, false, 0, "179x120 resize");

        PlanLayout tooShort = PlanLayout.compute(320, 119, ClientConfig.PlanLayoutMode.AUTO, PlanLayout.Page.LIST);
        assertTrue(tooShort.resizeNotice);
        assertClean(tooShort, PlanLayout.Page.LIST, false, 0, "320x119 resize");

        // WIDE requires >= 420x260 panel; below that it falls back safely to compact.
        PlanLayout wideFallback = PlanLayout.compute(400, 260, ClientConfig.PlanLayoutMode.WIDE, PlanLayout.Page.LIST);
        assertTrue(wideFallback.compact, "WIDE must fall back to compact when panel < 420x260");
        assertClean(wideFallback, PlanLayout.Page.LIST, false, 7, "400x260 WIDE fallback");

        PlanLayout wideAt432x272 = PlanLayout.compute(432, 272, ClientConfig.PlanLayoutMode.WIDE, PlanLayout.Page.LIST);
        assertFalse(wideAt432x272.compact, "WIDE enabled once 420x260 panel fits");
        assertClean(wideAt432x272, PlanLayout.Page.LIST, false, 7, "432x272 WIDE");

        PlanLayout forcedCompact = PlanLayout.compute(1280, 720, ClientConfig.PlanLayoutMode.COMPACT, PlanLayout.Page.LIST);
        assertTrue(forcedCompact.compact, "COMPACT always uses split pages");
        assertClean(forcedCompact, PlanLayout.Page.LIST, false, 7, "1280x720 COMPACT list");
        assertClean(PlanLayout.compute(1280, 720, ClientConfig.PlanLayoutMode.COMPACT, PlanLayout.Page.DETAIL),
                PlanLayout.Page.DETAIL, false, 7, "1280x720 COMPACT detail");
    }
}
