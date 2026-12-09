package com.clipstudio.local;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The paragraph check of the Word: a faithful rewrite passes, a story the class never told is marked red. */
public class FidelityChecks {
    private static final String CLASS =
            "entonces el rab dice mira la persona que guarda rencor es como el que toma veneno y espera que el otro se muera "
            + "eso dice la guemara en masejet yoma que hashem perdona al que perdona a los demás y el que no perdona "
            + "pues también a él le cuesta que lo perdonen entonces cuando uno llega a yom kipur tiene que limpiar el corazón "
            + "y pedir perdón a su compañero antes de pedirle perdón a hashem porque las faltas entre el hombre y su compañero "
            + "yom kipur no las perdona hasta que uno no pide perdón";

    @Test public void faithfulRewritePasses() {
        String para = "El Rab explica que quien guarda rencor es como quien toma veneno y espera que el otro muera. "
                + "La Guemará en Masejet Yomá enseña que Hashem perdona a quien perdona a los demás, y por eso antes de Yom Kipur "
                + "hay que limpiar el corazón y pedir perdón al compañero.";
        assertTrue(EditorialProject.said(para, CLASS, .45));
    }

    @Test public void inventedStoryIsFlagged() {
        String para = "Había una vez una hermana que vivía lejos de su familia y cada noche encendía una vela pensando en sus padres, "
                + "hasta que un día decidió viajar para reconciliarse con ellos después de muchos años de silencio.";
        assertFalse(EditorialProject.said(para, CLASS, .45));
    }

    @Test public void storyMixedIntoATeachingIsFlagged() {
        String para = "Su hermana menor, que estudiaba medicina en otra ciudad, le escribió una carta muy larga contándole "
                + "cómo había conocido a su esposo durante un viaje por las montañas.";
        assertFalse(EditorialProject.said(para, CLASS, .45));
    }
    @Test public void inventedSentenceHiddenInAFaithfulParagraphIsFound() {
        String para = "El Rab explica que quien guarda rencor es como quien toma veneno y espera que el otro muera. "
                + "Su hermana le escribió una carta muy larga desde Jerusalén contándole cómo había conocido a su esposo. "
                + "La Guemará en Masejet Yomá enseña que Hashem perdona a quien perdona a los demás.";
        assertFalse(EditorialProject.everySentenceSaid(para, CLASS));
        assertTrue(EditorialProject.everySentenceSaid("El Rab explica que quien guarda rencor es como quien toma veneno y espera que el otro muera.", CLASS));
    }
}
