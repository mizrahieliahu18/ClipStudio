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
