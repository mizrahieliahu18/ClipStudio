package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.util.ArrayList;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

/** The on-page editor used for real: tapping, deleting, bold, alignment, undo / redo, replace all. */
@RunWith(RobolectricTestRunner.class)
public class InlineBarChecks {
    private Activity a;
    private FrameLayout host;
    private InlineBar bar;
    private String doc;          // the "document" behind the bar (what the host keeps)
    private String saved;        // what the paragraph came back as
    private final InlineBar.Finder finder = new InlineBar.Finder() {
        public int count(String q) { int n = 0; for (int f = doc.indexOf(q); f >= 0; f = doc.indexOf(q, f + q.length())) n++; return n; }
        public int go(String q, int dir) { return count(q) > 0 ? 1 : 0; }
        public int replaceAll(String q, String with) { int n = count(q); doc = doc.replace(q, with); return n; }
        public void clear() { }
        public Object snapshot() { return doc; }
        public void restore(Object copy) { doc = (String) copy; }
    };

    @Before public void setUp() {
        a = Robolectric.buildActivity(Activity.class).setup().get();
        host = new FrameLayout(a);
        a.setContentView(host);
        bar = new InlineBar(a, host, finder, true);
        doc = "Hola mundo";
        saved = null;
    }

    private EditText open(String raw, char shown) {
        EditText e = new EditText(a);
        host.addView(e, new FrameLayout.LayoutParams(600, -2));
        bar.start();
        bar.edit(e, raw, shown, out -> { saved = out; doc = out; host.removeView(e); });
        ShadowLooper.idleMainLooper();
        return e;
    }
    private void tap(String what) {
        ArrayList<View> found = new ArrayList<>();
        host.findViewsWithText(found, what, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertFalse("no hay botón " + what, found.isEmpty());
        found.get(0).performClick();
        ShadowLooper.idleMainLooper();
    }
    private static boolean styled(Spanned t, int at, int style) {
        for (StyleSpan s : t.getSpans(at, at + 1, StyleSpan.class)) if ((s.getStyle() & style) != 0 && t.getSpanStart(s) <= at && t.getSpanEnd(s) > at) return true;
        return false;
    }

    @Test public void previewUntilEditing() {
        assertFalse(bar.on());
        tap("Editar");
        assertTrue(bar.on());
        tap("Terminar de editar");
        assertFalse(bar.on());
    }

    @Test public void marksBecomeRealStyleAndComeBack() {
        EditText e = open("Hola **mundo** y *más*", 'j');
        assertEquals("Hola mundo y más", e.getText().toString());
        assertTrue(styled(e.getText(), 6, Typeface.BOLD));
        assertTrue(styled(e.getText(), 14, Typeface.ITALIC));
        assertFalse(styled(e.getText(), 1, Typeface.BOLD));
        bar.finish();
        assertEquals("Hola **mundo** y *más*", saved); // nothing changed: exactly as it was
    }

    @Test public void deleteTakesTheLetterBeforeTheCursor() {
        EditText e = open("abcdef", 'j');
        e.setSelection(3);
        e.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        e.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
        assertEquals("abdef", e.getText().toString());
        assertEquals(View.TEXT_DIRECTION_LTR, e.getTextDirection());
    }

    @Test public void paragraphStartingWithHebrewStillLeftToRight() {
        EditText e = open("שלום dijo el Rab", 'j');
        assertEquals(View.TEXT_DIRECTION_LTR, e.getTextDirection());
        e.setSelection(e.length());
        e.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        assertEquals("שלום dijo el Ra", e.getText().toString());
    }

    @Test public void boldOnTheWordUnderTheCursorAndOffAgain() {
        EditText e = open("una palabra aqui", 'j');
        e.setSelection(6); // inside "palabra"
        tap("Negrita");
        assertTrue(styled(e.getText(), 4, Typeface.BOLD));
        assertTrue(styled(e.getText(), 10, Typeface.BOLD));
        assertFalse(styled(e.getText(), 12, Typeface.BOLD));
        bar.finish();
        assertEquals("una **palabra** aqui", saved);
    }

    @Test public void italicOnSelection() {
        EditText e = open("una palabra aqui", 'j');
        e.setSelection(0, 3);
        tap("Cursiva");
        bar.finish();
        assertEquals("*una* palabra aqui", saved);
    }

    @Test public void alignmentChangesForRealAndIsSaved() {
        EditText e = open("Un párrafo", 'j');
        assertEquals(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD, e.getJustificationMode());
        tap("Centrar");
        assertEquals(android.text.Layout.JUSTIFICATION_MODE_NONE, e.getJustificationMode());
        assertEquals(android.view.Gravity.CENTER_HORIZONTAL, e.getGravity() & android.view.Gravity.HORIZONTAL_GRAVITY_MASK);
        bar.finish();
        assertEquals("⟦c⟧ Un párrafo", saved);
    }

    @Test public void justifyOnAJustifiedParagraphChangesNothing() {
        open("Ya justificado", 'j');
        tap("Justificar");
        bar.finish();
        assertEquals("Ya justificado", saved);
    }

    @Test public void headingKeepsItsMark() {
        EditText e = open("## Un título", 'c');
        assertEquals("Un título", e.getText().toString());
        e.getText().append(" nuevo");
        bar.finish();
        assertEquals("## Un título nuevo", saved);
    }

    @Test public void undoAndRedoInsideTheParagraph() {
        EditText e = open("texto", 'j');
        e.setSelection(5);
        e.getText().insert(5, " largo");
        tap("Negrita");
        tap("Deshacer");
        assertFalse(styled(e.getText(), 0, Typeface.BOLD));
        assertEquals("texto largo", e.getText().toString());
        tap("Deshacer");
        assertEquals("texto", e.getText().toString());
        tap("Rehacer");
        assertEquals("texto largo", e.getText().toString());
    }

    @Test public void undoAfterSavingBringsTheParagraphBack() {
        EditText e = open("Hola mundo", 'j');
        e.getText().append(" cambiado");
        bar.finish();
        assertEquals("Hola mundo cambiado", doc);
        tap("Deshacer");
        assertEquals("Hola mundo", doc);
        tap("Rehacer");
        assertEquals("Hola mundo cambiado", doc);
    }

    @Test public void stripShowsOnlyWhileTyping() {
        bar.start();
        ArrayList<View> found = new ArrayList<>();
        host.findViewsWithText(found, "Negrita", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(found.isEmpty()); // not shown until a paragraph is open
        open("algo", 'j');
        host.findViewsWithText(found, "Negrita", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        View strip = (View) found.get(0).getParent();
        assertEquals(View.VISIBLE, strip.getVisibility());
        bar.finish();
        assertEquals(View.GONE, strip.getVisibility());
    }

    @Test public void boldStaysOnItsWord() {
        EditText e = open("a **b** c", 'j');
        assertTrue(styled(e.getText(), 2, Typeface.BOLD));
        assertFalse(styled(e.getText(), 4, Typeface.BOLD));
    }

    @Test public void marksRoundTrip() {
        for (String t : new String[]{"a **b c** d", "*x* y **z**", "sin nada", "**todo**", "uno *dos* tres **cuatro** cinco"})
            assertEquals(t, InlineBar.toMarks(InlineBar.fromMarks(t)));
    }
}
