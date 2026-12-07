package com.clipstudio.local;
public final class SubjectLockChecks {
    static float[] pose(float x,float y,float w){return new float[]{x,y,x-.05f,x+.05f,w};}
    static int choose(SubjectLock lock,float x,float[] color,double t,int i){
        return lock.pick(new float[][]{pose(x,.3f,.18f)},new float[][]{color},t,i);
    }
    public static void main(String[] args) {
        float[] dark={1,0},light={0,1};
        SubjectLock l=new SubjectLock(.3f);
        if(l.pick(new float[][]{pose(.3f,.3f,.18f),pose(.9f,.3f,.35f)},new float[][]{dark,light},0,0)!=0)
            throw new AssertionError("Selected person lost to a larger body");
        if(choose(l,.32f,light,.25,1)!=-1)throw new AssertionError("Wrong clothing accepted");
        if(choose(l,.33f,dark,.5,2)!=0)throw new AssertionError("Normal movement rejected");
        if(choose(l,.70f,null,2,8)!=-1)throw new AssertionError("Unverified distant subject");
        if(choose(l,.72f,dark,2.25,9)!=-1 || choose(l,.73f,dark,2.5,10)!=-1 || choose(l,.75f,dark,2.75,11)!=0)
            throw new AssertionError("Reacquisition must be confirmed across three frames");
        if(l.pick(new float[][]{pose(.73f,.3f,.18f),pose(.77f,.3f,.18f)},new float[][]{dark,dark},3,12)!=-1)
            throw new AssertionError("Ambiguous subjects should hold position");
        System.out.println("Subject selection, appearance, gaps and ambiguity verified.");
    }
}
