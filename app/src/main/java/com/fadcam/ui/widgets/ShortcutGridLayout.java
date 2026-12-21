package com.fadcam.ui.widgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.fadcam.R;
import com.fadcam.theme.FadCamThemeRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * ConstraintLayout for the Shortcuts & Widgets grids that paints connected internal
 * dividers between its Flow cells. It draws only internal vertical dividers between
 * adjacent cells in each row and horizontal dividers between wrapped rows, extending
 * vertical dividers through the inter-row gap so they meet the horizontal line.
 * Single-row grids (Picture, Quick Settings tiles) get vertical dividers only — never
 * a stray divider underneath the only row.
 */
public class ShortcutGridLayout extends ConstraintLayout {

    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float strokeWidth;

    public ShortcutGridLayout(@NonNull Context context) {
        super(context);
        init();
    }

    public ShortcutGridLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ShortcutGridLayout(@NonNull Context context, @Nullable AttributeSet attrs,
                              int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        strokeWidth = Math.max(1f, getResources().getDisplayMetrics().density);
        dividerPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStrokeWidth(strokeWidth);
        dividerPaint.setColor(dividerColor());
    }

    private int dividerColor() {
        try {
            return FadCamThemeRegistry.color(getContext(), R.attr.fadDivider);
        } catch (Throwable ignored) {
            return 0x33FFFFFF;
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        drawGridDividers(canvas);
        super.dispatchDraw(canvas);
    }

    private void drawGridDividers(Canvas canvas) {
        if (getChildCount() == 0) return;
        dividerPaint.setColor(dividerColor());

        List<View> cells = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == VISIBLE && child.isClickable()
                    && child.getWidth() > 0 && child.getHeight() > 0) {
                cells.add(child);
            }
        }
        if (cells.size() < 2) return;

        Collections.sort(cells, (a, b) -> {
            int top = Integer.compare(a.getTop(), b.getTop());
            return top != 0 ? top : Integer.compare(a.getLeft(), b.getLeft());
        });

        List<List<View>> rows = new ArrayList<>();
        for (View cell : cells) {
            if (rows.isEmpty()) {
                List<View> row = new ArrayList<>();
                row.add(cell);
                rows.add(row);
            } else {
                List<View> lastRow = rows.get(rows.size() - 1);
                if (Math.abs(cell.getTop() - lastRow.get(0).getTop()) <= 2) {
                    lastRow.add(cell);
                } else {
                    List<View> row = new ArrayList<>();
                    row.add(cell);
                    rows.add(row);
                }
            }
        }
        for (List<View> row : rows) {
            Collections.sort(row, Comparator.comparingInt(View::getLeft));
        }

        int gridLeft = Integer.MAX_VALUE;
        int gridRight = Integer.MIN_VALUE;
        for (List<View> row : rows) {
            for (View cell : row) {
                gridLeft = Math.min(gridLeft, cell.getLeft());
                gridRight = Math.max(gridRight, cell.getRight());
            }
        }
        if (gridLeft == Integer.MAX_VALUE || gridRight <= gridLeft) return;

        // Connect rows: horizontal rules between rows plus vertical dividers spanning
        // from the rule above through each row down to the rule below.
        for (int r = 0; r < rows.size(); r++) {
            List<View> row = rows.get(r);
            int rowTop = row.get(0).getTop();
            int rowBottom = row.get(0).getBottom();
            for (View cell : row) {
                rowBottom = Math.max(rowBottom, cell.getBottom());
            }
            float topBoundary = r == 0 ? rowTop
                    : (rows.get(r - 1).get(0).getBottom() + rowTop) / 2f;
            float bottomBoundary = r == rows.size() - 1 ? rowBottom
                    : (rowBottom + rows.get(r + 1).get(0).getTop()) / 2f;

            for (int c = 0; c + 1 < row.size(); c++) {
                View leftCell = row.get(c);
                View rightCell = row.get(c + 1);
                float x = (leftCell.getRight() + rightCell.getLeft()) / 2f;
                canvas.drawLine(x, topBoundary, x, bottomBoundary, dividerPaint);
            }

            if (r < rows.size() - 1) {
                float y = bottomBoundary;
                canvas.drawLine(gridLeft, y, gridRight, y, dividerPaint);
            }
        }
    }
}
