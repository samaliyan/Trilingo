package io.github.samaliyan.trilingo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LocaleSpan;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * The picture of "Scan text" with its words outlined. A tap chooses a word. A finger held on a line chooses that line,
 * and drawn on from there the lines it goes over (a finger that moves at once scrolls the page, as everywhere). For a
 * screen reader every word is an element of its own.
 */
@SuppressLint("ViewConstructor")
final class ScanPhoto extends View {
    interface Listener {
        void onWord(ScanText.Item w);

        /** {@code last}: the line the finger was on in the end. */
        void onLines(List<ScanPage.Line> lines, ScanPage.Line last);
    }

    /** Whether a word is among the saved words. */
    interface Saved {
        boolean test(ScanText.Item w);
    }

    private static final int BLUE = 0xFF2563EB, ORANGE = 0xFFEA580C, GREEN = 0xFF16A34A;

    private final Ui ui;
    private final ScanReader.Picture picture;
    private final ScrollView scroll;
    private final Listener listener;
    private final Saved saved;
    private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Map<ScanText.Item, Integer> colors = new HashMap<>();
    private List<ScanText.Item> words = new ArrayList<>();
    private ScanText.Item selected;
    private List<ScanPage.Line> chosen = Collections.emptyList();
    /** Picture to screen. */
    private float k = 1;

    // the finger
    private final int slop, edge;
    private float downX, downY, nowX, nowY;
    /** Where the finger is on the screen, and where it was when the first line was chosen (the page moves under it). */
    private float screenY, heldY;
    private boolean moved, held, choosing;
    private ScanPage.Line firstLine;
    private final Runnable hold = this::hold, creep = this::creep;

    ScanPhoto(Context c, Ui ui, ScanReader.Picture picture, ScrollView scroll, Saved saved, Listener listener) {
        super(c);
        this.ui = ui;
        this.picture = picture;
        this.scroll = scroll;
        this.saved = saved;
        this.listener = listener;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        edge = ui.dp(56);
        box.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        changed();
    }

    /** A word was saved or removed, or the words' levels are known now. */
    void changed() {
        colors.clear();
        more();
    }

    /** There is more of the picture or of its text: only the new words get their colours (a long one has thousands). */
    void more() {
        words = picture.page.words();
        for (ScanText.Item w : words) if (!colors.containsKey(w)) colors.put(w, saved.test(w) ? GREEN : w.above ? ORANGE : BLUE);
        if (colors.size() > words.size()) colors.keySet().retainAll(new HashSet<>(words));    // (a cut line that went)
        // a line read as a whole meanwhile takes the place of its cut one
        if (!picture.page.lines.containsAll(chosen)) chosen = Collections.emptyList();
        if (selected != null && !words.contains(selected)) selected = null;
        setContentDescription(picture.done ? getResources().getString(R.string.scan_photo_desc, words.size())
                : getResources().getString(R.string.scan_photo_reading));
        invalidate();
        if (nodes != null && listening()) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    void select(ScanText.Item w) {
        selected = w;
        chosen = Collections.emptyList();
        invalidate();
    }

    void choose(List<ScanPage.Line> lines) {
        chosen = lines;
        selected = null;
        invalidate();
    }

    void clear() {
        choose(Collections.emptyList());
    }

    /** Where a word is in this view. */
    Rect rect(ScanText.Item w) {
        return new Rect(Math.round(w.left * k), Math.round(w.top * k), Math.round(w.right * k), Math.round(w.bottom * k));
    }

    Rect rect(ScanPage.Line l) {
        return new Rect(Math.round(l.left * k), Math.round(l.top * k), Math.round(l.right * k), Math.round(l.bottom * k));
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        k = picture.w == 0 ? 1 : (float) w / picture.w;
        setMeasuredDimension(w, Math.round(picture.h * k));
    }

    @Override protected void onDraw(Canvas c) {
        fill.setColor(ui.surface);
        c.drawRect(0, 0, getWidth(), getHeight(), fill);          // its place, until the picture is there
        for (ScanReader.Tile t : picture.tiles) {
            r.set(0, t.top * k, picture.w * k, t.bottom * k);
            c.drawBitmap(t.bitmap, null, r, smooth);
        }
        fill.setColor(0x402563EB);
        for (ScanPage.Line l : chosen) {
            List<int[]> marks = ScanPage.marks(l);
            for (int[] m : marks) {
                r.set(m[0] * k, m[1] * k, m[2] * k, m[3] * k);
                if (marks.size() > 1) c.drawRect(r, fill);
                else {
                    r.inset(-ui.dp(3), -ui.dp(2));
                    c.drawRoundRect(r, ui.dp(4), ui.dp(4), fill);
                }
            }
        }
        for (ScanText.Item w : words) {
            Integer col = colors.get(w);
            int color = (col == null ? BLUE : col) & 0xFFFFFF;
            r.set(w.left * k, w.top * k, w.right * k, w.bottom * k);
            r.inset(-ui.dp(1.5f), -ui.dp(1.5f));
            // (both halves of a word divided at the line's end)
            if (selected != null && (w == selected || w == selected.other)) {
                fill.setColor(0x55000000 | color);
                c.drawRoundRect(r, ui.dp(3), ui.dp(3), fill);
            }
            // each kind has a shape of its own too: a thin frame, a thick one (saved), a thick line below (above the level)
            box.setColor(0xCC000000 | color);
            box.setStrokeWidth(ui.dp(col != null && col == GREEN ? 3 : 1.5f));
            c.drawRoundRect(r, ui.dp(3), ui.dp(3), box);
            if (col == null || col != ORANGE) continue;
            fill.setColor(0xFF000000 | color);
            c.drawRect(r.left, r.bottom - ui.dp(1), r.right, r.bottom + ui.dp(2.5f), fill);
        }
    }

    // ------------------------------------------------------------------ the finger

    @SuppressLint("ClickableViewAccessibility")              // (a screen reader has the words as elements, see below)
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = nowX = e.getX();
                downY = nowY = e.getY();
                screenY = e.getRawY();
                moved = held = choosing = false;
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!choosing) giveUp();
                return true;
            case MotionEvent.ACTION_MOVE:
                nowX = e.getX();
                nowY = e.getY();
                screenY = e.getRawY();
                if (choosing) {
                    drawOn();
                    removeCallbacks(creep);
                    creep();
                } else if (Math.hypot(nowX - downX, nowY - downY) > slop) giveUp();
                return true;
            case MotionEvent.ACTION_UP:
                boolean tap = !moved && !held;
                boolean lines = choosing;
                giveUp();
                if (lines) {
                    ScanPage.Line last = picture.page.at(nowX / k, nowY / k, Float.MAX_VALUE);
                    listener.onLines(chosen, last != null && chosen.contains(last) ? last : firstLine);
                } else if (tap) {
                    ScanText.Item best = ScanText.at(words, e.getX() / k, e.getY() / k, ui.dp(30) / k);
                    if (best != null) {
                        performClick();
                        listener.onWord(best);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (choosing) clear();
                giveUp();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void giveUp() {
        moved = true;
        choosing = false;
        removeCallbacks(hold);
        removeCallbacks(creep);
    }

    /** The finger stayed where it is: the line under it is chosen, and the page stays still while it draws on. */
    private void hold() {
        held = true;
        firstLine = picture.page.at(downX / k, downY / k, ui.dp(30) / k);
        if (firstLine == null) return;
        choosing = true;
        heldY = screenY;
        getParent().requestDisallowInterceptTouchEvent(true);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        selected = null;
        drawOn();
    }

    private void drawOn() {
        List<ScanPage.Line> now = picture.page.chosen(firstLine, downX / k, downY / k, nowX / k, nowY / k);
        if (now.equals(chosen)) return;
        chosen = now;
        invalidate();
    }

    /** Drawn to the upper or lower end of what is on the screen, the page moves on under the finger ({@link ScanPage#creep}). */
    private void creep() {
        if (!choosing) return;
        Rect seen = new Rect();
        if (!getLocalVisibleRect(seen)) return;
        int go = ScanPage.creep(nowY, screenY - heldY, seen.top, seen.bottom, getHeight(), edge, slop, ui.dp(10));
        if (go == 0) return;
        int before = scroll.getScrollY();
        scroll.scrollBy(0, go);
        int by = scroll.getScrollY() - before;
        if (by == 0) return;
        nowY += by;                                              // the finger is still, the picture under it is not
        drawOn();
        postOnAnimation(creep);
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override protected void onDetachedFromWindow() {
        giveUp();
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ for a screen reader: each word an element

    private Nodes nodes;
    /** The words that have had a number: it stays theirs when more lines are read above them. */
    private final List<ScanText.Item> numbered = new ArrayList<>();
    private final Map<ScanText.Item, Integer> numbers = new HashMap<>();
    private int focused = View.NO_ID, hovered = View.NO_ID;

    private boolean listening() {
        AccessibilityManager am = getContext().getSystemService(AccessibilityManager.class);
        return am != null && am.isEnabled();
    }

    private int number(ScanText.Item w) {
        Integer n = numbers.get(w);
        if (n == null) {
            numbers.put(w, n = numbered.size());
            numbered.add(w);
        }
        return n;
    }

    private ScanText.Item word(int number) {
        ScanText.Item w = number < 0 || number >= numbered.size() ? null : numbered.get(number);
        return w != null && colors.containsKey(w) ? w : null;
    }

    /** What is said of a word, in its own language's voice where the screen reader has one. */
    private CharSequence said(ScanText.Item w) {
        Integer col = colors.get(w);
        String s = col != null && col == GREEN ? getResources().getString(R.string.scan_word_saved, w.word())
                : col != null && col == ORANGE ? getResources().getString(R.string.scan_word_above, w.word()) : w.word();
        Lang l = w.lang != null ? w.lang : picture.lang;
        int at = s.indexOf(w.word());
        if (l == null || at < 0) return s;
        SpannableString b = new SpannableString(s);
        b.setSpan(new LocaleSpan(Speech.locale(l)), at, at + w.word().length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b;
    }

    @Override public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        if (nodes == null) nodes = new Nodes();
        return nodes;
    }

    /** Touched by a finger that looks for something (a screen reader is on): the word under it. */
    @Override protected boolean dispatchHoverEvent(MotionEvent e) {
        AccessibilityManager am = getContext().getSystemService(AccessibilityManager.class);
        if (am == null || !am.isEnabled() || !am.isTouchExplorationEnabled()) return super.dispatchHoverEvent(e);
        boolean out = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT;
        ScanText.Item w = out ? null : ScanText.at(words, e.getX() / k, e.getY() / k, ui.dp(12) / k);
        int now = w == null ? View.NO_ID : number(w), before = hovered;
        if (now != before) {
            hovered = now;
            if (now != View.NO_ID) tell(now, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            if (before != View.NO_ID) tell(before, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
        }
        return now != View.NO_ID || before != View.NO_ID || super.dispatchHoverEvent(e);
    }

    private void tell(int number, int type) {
        ScanText.Item w = word(number);
        if (w == null || !listening() || getParent() == null) return;
        @SuppressWarnings("deprecation") AccessibilityEvent ev = AccessibilityEvent.obtain(type);
        ev.setPackageName(getContext().getPackageName());
        ev.setClassName(View.class.getName());
        ev.setContentDescription(said(w));
        ev.setEnabled(true);
        ev.setSource(this, number);
        getParent().requestSendAccessibilityEvent(this, ev);
    }

    private final class Nodes extends AccessibilityNodeProvider {
        @SuppressWarnings("deprecation")
        @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int number) {
            if (number == HOST_VIEW_ID) {
                AccessibilityNodeInfo host = AccessibilityNodeInfo.obtain(ScanPhoto.this);
                onInitializeAccessibilityNodeInfo(host);
                for (ScanText.Item w : words) host.addChild(ScanPhoto.this, number(w));
                return host;
            }
            ScanText.Item w = word(number);
            if (w == null) return null;
            AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ScanPhoto.this, number);
            n.setPackageName(getContext().getPackageName());
            n.setClassName(View.class.getName());
            n.setParent(ScanPhoto.this);
            n.setContentDescription(said(w));
            n.setEnabled(true);
            Rect at = rect(w), seen = new Rect();
            n.setBoundsInParent(at);
            // (cut to what is on the screen: a tap in its middle must hit it)
            n.setVisibleToUser(isShown() && getLocalVisibleRect(seen) && at.intersect(seen));
            int[] origin = new int[2];
            getLocationOnScreen(origin);
            at.offset(origin[0], origin[1]);
            n.setBoundsInScreen(at);
            n.setClickable(true);
            n.setLongClickable(true);
            n.setSelected(w == selected);
            n.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, getResources().getString(R.string.tab_translate)));
            n.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, getResources().getString(R.string.scan_choose_line)));
            n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN);
            n.setAccessibilityFocused(number == focused);
            n.addAction(number == focused ? AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                    : AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
            return n;
        }

        @Override public boolean performAction(int number, int action, Bundle args) {
            if (number == HOST_VIEW_ID) return performAccessibilityAction(action, args);
            ScanText.Item w = word(number);
            if (w == null) return false;
            if (action == AccessibilityNodeInfo.ACTION_CLICK) {
                tell(number, AccessibilityEvent.TYPE_VIEW_CLICKED);
                listener.onWord(w);
            } else if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                ScanPage.Line l = picture.page.lines.get(w.line);
                choose(Collections.singletonList(l));
                listener.onLines(chosen, l);
            } else if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                if (focused == number) return false;
                if (focused != View.NO_ID) tell(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                focused = number;
                invalidate();
                tell(number, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
            } else if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
                if (focused != number) return false;
                focused = View.NO_ID;
                invalidate();
                tell(number, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
            } else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId()) {
                Rect at = rect(w);
                at.inset(0, -ui.dp(24));
                return requestRectangleOnScreen(at);
            } else return false;
            return true;
        }

        @Override public AccessibilityNodeInfo findFocus(int focus) {
            return focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY && focused != View.NO_ID ? createAccessibilityNodeInfo(focused) : null;
        }
    }
}
