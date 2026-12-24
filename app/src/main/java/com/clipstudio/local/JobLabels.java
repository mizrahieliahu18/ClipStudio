package com.clipstudio.local;

/** What a background job is, in words ("Word y folleto · La ultima guerra"), and what it makes. */
final class JobLabels {
    private JobLabels() { }
    /** What kind of job it is, in words: "Word y folleto", "Folleto", "Clips", "Rehacer clip"… */
    static String kind(org.json.JSONObject d){
        String k=d.optString("kind","clips");
        switch(k){
            case "word":return d.optBoolean("brief")?(d.has("wantWord")&&d.optBoolean("wantWord")?"Word y folleto":"Folleto"):"Word";
            case "redo":return "Rehacer clip";
            case "export":return "Exportar clips";
            case "batch":return "Proyecto nuevo";
            case "translate":return "Traducción";
            case "finish":return "Terminar de pulir";
            default:return "Clips";
        }
    }
    /** Only the folleto is made (the Word is not touched). */
    static boolean onlyBrief(org.json.JSONObject d){return d.optBoolean("brief")&&(d.optString("kind").equals("batch")?!d.optBoolean("wantWord",true):!(d.has("wantWord")&&d.optBoolean("wantWord")));}
    /** What is happening with this job and what to do, for whoever has to say it. */
    static Situation now(org.json.JSONObject d,boolean running){
        long at=d.optLong("wakeAt");return Situation.of(d.optString("state"),d.optString("message"),running,at,at>System.currentTimeMillis()-10*60_000L?WakeUp.hour(at):"");
    }
    /** Finished: "Tu Word está listo". */
    static String done(org.json.JSONObject d){
        switch(d.optString("kind","clips")){
            case "word":return onlyBrief(d)?"Tu folleto está listo":d.optBoolean("brief")?"Tu Word y tu folleto están listos":"Tu Word está listo";
            case "translate":return d.optString("title").isEmpty()?"Tu libro avanzó":d.optString("title");
            case "finish":return "Terminé de pulir tu Word";
            case "batch":return "Tu proyecto está listo";
            case "redo":return "Subtítulos rehechos";
            case "export":return "Tus videos están guardados";
            default:return "Tus clips están listos";
        }
    }
    /** Kind and name together, so a job always says what it is: "Word y folleto · La ultima guerra". */
    static String label(org.json.JSONObject d){
        String kind=kind(d),title=d.optString("title",d.optString("projectName","")).trim();
        if(title.isEmpty())return kind;
        return title.startsWith(kind)?title:kind+" · "+title;
    }
    static boolean makes(org.json.JSONObject d,ProjectFolders.Folder f,String output){
        String kind=d.optString("kind");
        if(!kind.equals("word")&&!kind.equals("batch"))return false;
        String src=d.optString("url").isEmpty()?d.optString("local"):d.optString("url");
        if(src.isEmpty()||!ProjectFolders.key(src).equals(f.key()))return false;
        boolean brief=d.optBoolean("brief");
        if(output.equals("brief"))return brief;
        // The Word: every Word job, except a folleto alone.
        return kind.equals("batch")?d.optBoolean("wantWord",true):!(brief&&!d.has("wantWord"));
    }
}
