package com.clipstudio.local;

/** One shared contract for creating and regenerating the three editorial outputs. */
enum EditorialOutput {
    WORD("full","Word completo",true,false),
    BOOKLET("brief","Folleto",false,true),
    BOTH("both","Word y folleto",true,true);
    final String code,label;
    final boolean word,brief;
    EditorialOutput(String code,String label,boolean word,boolean brief){
        this.code=code;this.label=label;this.word=word;this.brief=brief;
    }
    static String[] labels(){
        EditorialOutput[] all=values();String[] labels=new String[all.length];
        for(int i=0;i<all.length;i++)labels[i]=all[i].label;
        return labels;
    }
    static EditorialOutput at(int i){return i>=0&&i<values().length?values()[i]:WORD;}
    static EditorialOutput fromCode(String code){
        for(EditorialOutput output:values())if(output.code.equals(code))return output;
        return WORD;
    }
    static EditorialOutput fromFlags(boolean word,boolean brief){
        return brief?(word?BOTH:BOOKLET):WORD;
    }
}
