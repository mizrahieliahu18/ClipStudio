package com.clipstudio.local;

import java.util.*;
public final class EditorialQualityChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static boolean reason(EditorialQuality.Result r,String fragment){return r.findings.stream().anyMatch(f->f.reason.contains(fragment));}
    public static void main(String[] args)throws Exception{
        String source="[00:09:25] La fecha es el 4 de diciembre. [00:37:13] La palabra 33 es buena. El texto enseña a actuar con bondad.";
        String draft="## Una enseñanza\n\n## + (Texto 5,7)\n\nLa práctica es a las cuatro de la noche.\n\nOcho días después, el día 33 llega.\n\nLa enseñanza permanece. !! La frase \"ejemplo\" resulta incomprensible.\n\n##\n\n+ [Pasuk no identificado]\n\nLa referencia a un texto requiere revisión.";
        EditorialQuality.Result r=EditorialQuality.inspect(source,draft);
        check(!r.text.contains("Texto 5,7"),"Unsupported reference-only heading");
        check(reason(r,"Referencia sin respaldo"),"Reference recorded in review");
        check(r.text.contains("!! La práctica es a las cuatro de la noche."),"Date converted to hour flagged");
        check(r.text.contains("!! Ocho días después, el día 33 llega."),"Word position converted to day flagged");
        check(r.text.contains("La enseñanza permanece.")&&!r.text.contains("resulta incomprensible"),"Inline note moved, content kept");
        check(!r.text.contains("Pasuk no identificado")&&!r.text.contains("requiere revisión"),"Editorial notes kept outside body");
        check(reason(r,"Nota editorial separada"),"Note kept in findings");
        String exact="La fuente cita Libro 4, Pasuk 6, y lo explica.";
        EditorialQuality.Result valid=EditorialQuality.inspect(exact,"La fuente cita [Libro 4, 6].");
        check(valid.findings.isEmpty()&&valid.text.contains("[Libro 4, 6]"),"Explicit reference must survive");
        String paragraph="Un párrafo largo con una enseñanza clara que no debe duplicarse cuando termina una sección y comienza la siguiente.";
        EditorialQuality.Result duplicate=EditorialQuality.inspect(paragraph,paragraph+"\n\n"+paragraph);
        check(reason(duplicate,"repetido")&&duplicate.text.contains("!! "+paragraph),"Repeated paragraph flagged, not deleted");
        String original="Primera parte. ".repeat(400)+"\n\n!! Duda sin resolver.\n\nÚltima enseñanza.";
        List<String> chunks=EditorialQuality.sections(original,2200);
        check(chunks.size()>2,"Long booklet is split");
        check(chunks.stream().anyMatch(x->x.equals("!! Duda sin resolver.")),"Unresolved text retained separately");
        check(chunks.stream().allMatch(x->x.length()<=2200),"Bounded normal sections");
        check(EditorialProtocol.normalize(original).equals(EditorialProtocol.normalize(String.join("\n",chunks))),"No content lost by chunking");
        check(!EditorialProtocol.RULES.contains("[Bereshit 5, 7]")&&!EditorialProtocol.RULES.contains("[Shabat 88B]")&&!EditorialProtocol.RULES.contains("[Yeshayá 57, 20]"),"No factual format examples in prompt");
        System.out.println("EditorialQualityChecks OK");
    }
}
