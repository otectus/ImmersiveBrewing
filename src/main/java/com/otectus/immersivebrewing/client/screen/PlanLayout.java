package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.config.ClientConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, side-effect-free geometry solver for {@link KettlePlanScreen} (§6.2).
 *
 * <p>Preserves the verified 320×240 compact baseline ({@code 308×228}, 4 list rows {@code [60, 140)}, page label at
 * {@code 150}, carrier at {@code 162}, paging/quantity at {@code 183}, footer at {@code 204}) and the 480×300 wide
 * dual-column baseline ({@code 420×260}, 7 rows ending at {@code 200}). Allocates bottom controls first so list rows
 * never intrude on labels, automatically moves filters and quantity to a scrollable settings page when compact list
 * rows would drop to zero (panel height below {@code 158}), and falls back to a resize notice plus Back below
 * {@code 180×120}.
 */
public final class PlanLayout {
    public static final int ROW = 20;
    public static final int MAX_PANEL_W = 420;
    public static final int MAX_PANEL_H = 260;
    public static final int EXTERIOR_PAD = 12;
    public static final int AUTO_WIDE_W = 480;
    public static final int AUTO_WIDE_H = 300;
    public static final int MIN_VIEWPORT_W = 180;
    public static final int MIN_VIEWPORT_H = 120;
    public static final int MIN_WIDE_LIST_W = 156;
    public static final int MIN_WIDE_DETAIL_W = 220;
    public static final int MAX_PAGE_ROWS = 24;

    public enum Page { LIST, DETAIL, SETTINGS }

    /** Half-open screen rectangle {@code [x, x + w) × [y, y + h)}. */
    public record Rect(int x, int y, int w, int h) {
        public static final Rect EMPTY = new Rect(0, 0, 0, 0);

        public boolean isEmpty() {
            return w <= 0 || h <= 0;
        }

        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        public boolean contains(double mx, double my) {
            return !isEmpty() && mx >= x && mx < right() && my >= y && my < bottom();
        }

        public boolean overlaps(Rect other) {
            if (isEmpty() || other.isEmpty()) return false;
            return x < other.right() && other.x < right() && y < other.bottom() && other.y < bottom();
        }
    }

    public final int viewportW;
    public final int viewportH;
    public final boolean resizeNotice;
    public final boolean compact;
    public final boolean settingsPageRequired;
    public final int px, py, pw, ph;
    public final int listW;
    public final int listTopY;
    public final int rows;
    public final int pageLabelY;

    public final Rect titleRect;
    public final Rect infoButton;
    public final Rect search;
    public final Rect filterButton;
    public final Rect alternativesButton;
    public final Rect listInset;
    public final Rect detailArea;
    public final Rect settingsArea;

    public final Rect carrierButton;
    public final Rect previousButton;
    public final Rect servingsButton;
    public final Rect nextButton;

    public final Rect togglePageButton;
    public final Rect settingsButton;
    public final Rect kitsButton;
    public final Rect operationButton;

    public final Rect backButton;
    public final Rect brewButton;
    public final Rect favoriteButton;

    private PlanLayout(int viewportW, int viewportH, ClientConfig.PlanLayoutMode mode, Page page) {
        this.viewportW = viewportW;
        this.viewportH = viewportH;
        this.resizeNotice = viewportW < MIN_VIEWPORT_W || viewportH < MIN_VIEWPORT_H;

        int maxW = Math.max(1, viewportW - EXTERIOR_PAD);
        int maxH = Math.max(1, viewportH - EXTERIOR_PAD);
        this.pw = Math.min(maxW, MAX_PANEL_W);
        this.ph = Math.min(maxH, MAX_PANEL_H);
        this.px = (viewportW - pw) / 2;
        this.py = (viewportH - ph) / 2;

        int candidateWideListW = Math.max(130, pw * 2 / 5);
        int candidateWideDetailW = pw - candidateWideListW - 12;
        boolean canBeWide = !resizeNotice && pw >= MAX_PANEL_W && ph >= MAX_PANEL_H
                && candidateWideListW >= MIN_WIDE_LIST_W && candidateWideDetailW >= MIN_WIDE_DETAIL_W;
        boolean wantWide = switch (mode) {
            case COMPACT -> false;
            case WIDE -> canBeWide;
            case AUTO -> !resizeNotice && viewportW >= AUTO_WIDE_W && viewportH >= AUTO_WIDE_H && canBeWide;
        };
        this.compact = !wantWide;

        this.titleRect = new Rect(px + 6, py + 6, Math.max(20, pw - 36), 10);
        this.infoButton = new Rect(px + pw - 23, py + 4, 17, 12);

        if (resizeNotice) {
            this.settingsPageRequired = false;
            this.listW = Math.max(20, pw - 12);
            this.listTopY = py + 24;
            this.rows = 0;
            this.pageLabelY = py + ph - 36;
            int footerY = py + ph - 22;
            int backW = Math.min(Math.max(40, pw - 12), 120);
            this.backButton = new Rect(px + (pw - backW) / 2, Math.max(py + 2, footerY), backW, Math.min(18, Math.max(12, ph - 4)));
            this.search = Rect.EMPTY;
            this.filterButton = Rect.EMPTY;
            this.alternativesButton = Rect.EMPTY;
            this.listInset = Rect.EMPTY;
            this.detailArea = new Rect(px + 6, py + 20, Math.max(20, pw - 12), Math.max(1, backButton.y() - (py + 22)));
            this.settingsArea = Rect.EMPTY;
            this.carrierButton = Rect.EMPTY;
            this.previousButton = Rect.EMPTY;
            this.servingsButton = Rect.EMPTY;
            this.nextButton = Rect.EMPTY;
            this.togglePageButton = Rect.EMPTY;
            this.settingsButton = Rect.EMPTY;
            this.kitsButton = Rect.EMPTY;
            this.operationButton = Rect.EMPTY;
            this.brewButton = Rect.EMPTY;
            this.favoriteButton = Rect.EMPTY;
            return;
        }

        if (!compact) {
            // Wide dual-column layout: matches verified 480x300 (420x260) geometry.
            this.settingsPageRequired = false;
            this.listW = candidateWideListW;
            this.listTopY = py + 60;
            int footerY = py + ph - 24;
            int carrierY = py + ph - 46;
            this.pageLabelY = py + ph - 60;
            this.rows = Math.min(MAX_PAGE_ROWS, Math.max(0, (pageLabelY - listTopY) / ROW));

            this.search = new Rect(px + 6, py + 20, listW - 6, 14);
            this.filterButton = new Rect(px + 6, py + 38, listW - 42, 18);
            this.alternativesButton = new Rect(px + listW - 32, py + 38, 26, 18);
            this.listInset = new Rect(px + 5, listTopY - 2, listW - 10, rows * ROW + 2);

            this.carrierButton = new Rect(px + 6, carrierY, listW - 12, 18);
            this.previousButton = new Rect(px + 6, footerY, 22, 18);
            this.servingsButton = new Rect(px + 30, footerY, listW - 62, 18);
            this.nextButton = new Rect(px + listW - 30, footerY, 22, 18);

            int opY = py + ph - 66;
            int kitsY = py + ph - 46;
            int actionW = (pw - listW - 40) / 2;
            this.operationButton = new Rect(px + listW + 8, opY, pw - listW - 16, 18);
            this.kitsButton = new Rect(px + listW + 8, kitsY, pw - listW - 16, 18);
            this.backButton = new Rect(px + listW + 8, footerY, actionW, 18);
            this.favoriteButton = new Rect(px + listW + actionW + 10, footerY, 18, 18);
            this.brewButton = new Rect(px + pw - actionW - 6, footerY, actionW, 18);
            this.togglePageButton = Rect.EMPTY;
            this.settingsButton = Rect.EMPTY;
            this.detailArea = new Rect(px + listW + 6, py + 20, pw - listW - 12, Math.max(20, opY - (py + 20) - 4));
            this.settingsArea = Rect.EMPTY;
            return;
        }

        // Compact layout: allocate bottom rows first with >= 2px vertical gap.
        this.listW = pw - 12;
        int footerY = py + ph - 24;
        int nominalPagingY = footerY - 21;   // py + ph - 45 (3px gap above footer)
        int nominalCarrierY = nominalPagingY - 21; // py + ph - 66 (3px gap above paging)
        int nominalPageLabelY = nominalCarrierY - 12; // py + ph - 78 (2px gap above carrier)
        int nominalRows = Math.min(MAX_PAGE_ROWS, Math.max(0, (nominalPageLabelY - (py + 60)) / ROW));
        this.settingsPageRequired = nominalRows <= 0;

        if (!settingsPageRequired) {
            // Standard compact layout: matches verified 320x240 (308x228) geometry exactly.
            this.listTopY = py + 60;
            this.pageLabelY = nominalPageLabelY;
            this.rows = nominalRows;

            this.search = new Rect(px + 6, py + 20, listW - 6, 14);
            this.filterButton = new Rect(px + 6, py + 38, listW - 42, 18);
            this.alternativesButton = new Rect(px + listW - 32, py + 38, 26, 18);
            this.listInset = new Rect(px + 5, listTopY - 2, listW - 10, rows * ROW + 2);

            this.carrierButton = new Rect(px + 6, nominalCarrierY, listW - 12, 18);
            this.previousButton = new Rect(px + 6, nominalPagingY, 22, 18);
            this.servingsButton = new Rect(px + 30, nominalPagingY, listW - 62, 18);
            this.nextButton = new Rect(px + listW - 30, nominalPagingY, 22, 18);

            int compactListSplit = (listW - 16) / 2;
            int compactDetailPair = pw - 12 - 18 - 8;
            int compactDetailHalf = compactDetailPair / 2;
            int kitsY = footerY - 22;   // py + ph - 46 (4px gap)
            int opY = kitsY - 21;       // py + ph - 67 (3px gap)
            int toggleY = opY - 21;     // py + ph - 88 (3px gap)

            this.kitsButton = new Rect(px + 6, kitsY, pw - 12, 18);
            this.operationButton = new Rect(px + 6, opY, pw - 12, 18);
            this.togglePageButton = page == Page.DETAIL
                    ? new Rect(px + 6, toggleY, pw - 12, 18)
                    : new Rect(px + 6 + compactListSplit + 4, footerY, listW - 12 - compactListSplit - 4, 18);
            this.settingsButton = Rect.EMPTY;
            this.backButton = new Rect(px + 6, footerY, page == Page.DETAIL ? compactDetailHalf : compactListSplit, 18);
            this.brewButton = new Rect(px + 6 + compactDetailHalf + 4, footerY, compactDetailPair - compactDetailHalf, 18);
            this.favoriteButton = new Rect(px + pw - 24, footerY, 18, 18);
            this.detailArea = new Rect(px + 6, py + 20, pw - 12, Math.max(20, toggleY - (py + 20) - 4));
            this.settingsArea = Rect.EMPTY;
        } else {
            // Ultra-short compact layout (ph < 158, viewport >= 180x120):
            // Move filters, carrier, paging & quantity to a dedicated scrollable SETTINGS page and reserve a single footer.
            this.listTopY = py + 22;
            this.pageLabelY = footerY - 12;
            this.rows = Math.min(MAX_PAGE_ROWS, Math.max(1, (pageLabelY - listTopY) / ROW));
            this.listInset = new Rect(px + 5, listTopY - 2, listW - 10, rows * ROW + 2);

            this.settingsArea = new Rect(px + 6, py + 20, pw - 12, Math.max(24, footerY - (py + 20) - 4));
            int innerW = Math.max(80, settingsArea.w() - 10);
            this.search = new Rect(px + 6, py + 22, innerW, 14);
            this.filterButton = new Rect(px + 6, py + 38, Math.max(40, innerW - 30), 18);
            this.alternativesButton = new Rect(px + 6 + Math.max(40, innerW - 30) + 4, py + 38, 26, 18);
            this.carrierButton = new Rect(px + 6, py + 58, innerW, 18);
            this.previousButton = new Rect(px + 6, py + 78, 22, 18);
            this.servingsButton = new Rect(px + 30, py + 78, Math.max(32, innerW - 48), 18);
            this.nextButton = new Rect(px + 30 + Math.max(32, innerW - 48) + 2, py + 78, 22, 18);

            int usableW = pw - 12;
            if (page == Page.SETTINGS) {
                int half = (usableW - 4) / 2;
                this.backButton = new Rect(px + 6, footerY, half, 18);
                this.togglePageButton = new Rect(px + 6 + half + 4, footerY, usableW - half - 4, 18);
                this.settingsButton = Rect.EMPTY;
                this.brewButton = Rect.EMPTY;
                this.favoriteButton = Rect.EMPTY;
                this.kitsButton = Rect.EMPTY;
                this.operationButton = Rect.EMPTY;
                this.detailArea = Rect.EMPTY;
            } else if (page == Page.DETAIL) {
                int favW = 18;
                int remain = usableW - favW - 6;
                int backW = Math.max(34, remain * 28 / 100);
                int resultsW = Math.max(42, remain * 38 / 100);
                int brewW = Math.max(34, remain - backW - resultsW);
                this.backButton = new Rect(px + 6, footerY, backW, 18);
                this.togglePageButton = new Rect(backButton.right() + 2, footerY, resultsW, 18);
                this.brewButton = new Rect(togglePageButton.right() + 2, footerY, brewW, 18);
                this.favoriteButton = new Rect(px + pw - 6 - favW, footerY, favW, 18);
                this.settingsButton = Rect.EMPTY;

                int opY = footerY - 20;
                int kitsY = opY - 20;
                this.operationButton = new Rect(px + 6, opY, usableW, 18);
                this.kitsButton = new Rect(px + 6, kitsY, usableW, 18);
                this.detailArea = new Rect(px + 6, py + 20, usableW, Math.max(18, kitsY - (py + 20) - 2));
            } else {
                // LIST page with single footer: Back | Settings | Route
                int third = (usableW - 6) / 3;
                this.backButton = new Rect(px + 6, footerY, third, 18);
                this.settingsButton = new Rect(backButton.right() + 3, footerY, third, 18);
                this.togglePageButton = new Rect(settingsButton.right() + 3, footerY, usableW - third * 2 - 6, 18);
                this.brewButton = Rect.EMPTY;
                this.favoriteButton = Rect.EMPTY;
                this.kitsButton = Rect.EMPTY;
                this.operationButton = Rect.EMPTY;
                this.detailArea = Rect.EMPTY;
            }
        }
    }

    public static PlanLayout compute(int viewportW, int viewportH, ClientConfig.PlanLayoutMode mode, Page page) {
        return new PlanLayout(viewportW, viewportH, mode == null ? ClientConfig.PlanLayoutMode.AUTO : mode,
                page == null ? Page.LIST : page);
    }

    public Rect rowRect(int rowIndex) {
        return new Rect(px + 6, listTopY + rowIndex * ROW, listW - 12, ROW - 2);
    }

    /** Scrollable settings controls translated by {@code scrollOffset} (only used when {@link #settingsPageRequired}). */
    public Rect settingsChildRect(Rect base, int scrollOffset) {
        return new Rect(base.x(), base.y() - scrollOffset, base.w(), base.h());
    }

    /** Total virtual height of the settings page content (used to clamp its scroll offset). */
    public int settingsContentHeight() {
        return 78;
    }

    /** All interactive widget rectangles visible in the requested state (for layout invariant testing). */
    public List<Rect> visibleWidgets(Page page, boolean problemOnly, int visibleRowCount) {
        List<Rect> out = new ArrayList<>();
        if (resizeNotice || problemOnly) {
            if (!backButton.isEmpty()) out.add(backButton);
            return out;
        }
        if (!infoButton.isEmpty()) out.add(infoButton);
        if (!compact) {
            out.add(search);
            out.add(filterButton);
            out.add(alternativesButton);
            int shown = Math.min(rows, Math.max(0, visibleRowCount));
            for (int i = 0; i < shown; i++) out.add(rowRect(i));
            out.add(carrierButton);
            out.add(previousButton);
            out.add(servingsButton);
            out.add(nextButton);
            out.add(operationButton);
            out.add(kitsButton);
            out.add(backButton);
            out.add(favoriteButton);
            out.add(brewButton);
            return out;
        }
        if (settingsPageRequired) {
            if (page == Page.SETTINGS) {
                out.add(backButton);
                out.add(togglePageButton);
                return out;
            }
            if (page == Page.DETAIL) {
                out.add(kitsButton);
                out.add(operationButton);
                out.add(backButton);
                out.add(togglePageButton);
                out.add(brewButton);
                out.add(favoriteButton);
                return out;
            }
            int shown = Math.min(rows, Math.max(0, visibleRowCount));
            for (int i = 0; i < shown; i++) out.add(rowRect(i));
            out.add(backButton);
            out.add(settingsButton);
            out.add(togglePageButton);
            return out;
        }
        if (page == Page.DETAIL) {
            out.add(togglePageButton);
            out.add(operationButton);
            out.add(kitsButton);
            out.add(backButton);
            out.add(brewButton);
            out.add(favoriteButton);
            return out;
        }
        out.add(search);
        out.add(filterButton);
        out.add(alternativesButton);
        int shown = Math.min(rows, Math.max(0, visibleRowCount));
        for (int i = 0; i < shown; i++) out.add(rowRect(i));
        out.add(carrierButton);
        out.add(previousButton);
        out.add(servingsButton);
        out.add(nextButton);
        out.add(backButton);
        out.add(togglePageButton);
        return out;
    }
}
