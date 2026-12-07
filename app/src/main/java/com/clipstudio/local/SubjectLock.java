package com.clipstudio.local;

/** Conservative continuity of a selected subject. Appearance is clothing only, not face recognition. */
final class SubjectLock {
    private float x, y=-1, width=-1;
    private double last=-1;
    private float[] reference, recent;
    private int pendingCount, pendingIndex=-2;
    private float pendingX, pendingY;
    private float[] pendingColors;

    SubjectLock(float chosenX) { x=chosenX>=0?chosenX:-1; }

    /** Returns a confident pose or -1 to keep the last confirmed position. */
    int pick(float[][] poses,float[][] colors,double t,int index) {
        int best=-1;
        double bestCost=Double.POSITIVE_INFINITY,second=Double.POSITIVE_INFINITY;
        double gap=last<0?0:Math.max(0,t-last);
        boolean recovering=last>=0 && gap>.8;
        for(int i=0;i<poses.length;i++){
            float[] q=poses[i],c=colors[i];
            if(q==null)continue;
            double cost;
            if(last<0 && x<0)cost=-q[4]*4;
            else {
                double reach=last<0?.20:Math.min(.52,.09+.55*gap);
                if(recovering && reference!=null)reach=1.0;
                double dx=Math.abs(q[0]-x),dy=y<0?0:Math.abs(q[1]-y);
                if(dx>reach || (last>=0&&!recovering&&dy>.22))continue;
                double size=width>0?Math.abs(q[4]-width)/Math.max(q[4],width):0;
                if(last>=0 && size>(recovering?.74:.62))continue;
                double appearance=0;
                if(reference!=null){
                    if(c==null && (recovering||dx>.07||dy>.08))continue;
                    if(c!=null){
                        double original=distance(reference,c),near=distance(recent,c);
                        if(original>(recovering?.35:.48)||near>(recovering?.36:.45))continue;
                        appearance=2.1*original+1.0*near;
                    }
                }else if(recovering && (dx>.12||dy>.12))continue;
                cost=(recovering&&reference!=null?.35:1.0)*dx/reach + .65*dy + .55*size + appearance;
            }
            if(cost<bestCost){second=bestCost;bestCost=cost;best=i;}
            else if(cost<second)second=cost;
        }
        // Do not resolve lookalikes by arbitrary detector order.
        if(best<0 || ((last>=0||x>=0)&&second-bestCost<(recovering?.22:.13))){
            resetPending();return -1;
        }
        float[] q=poses[best],c=colors[best];
        boolean confirm=recovering || (last>=0 && Math.abs(q[0]-x)>.16);
        if(confirm){
            boolean consecutive=pendingIndex==index-1 && Math.abs(q[0]-pendingX)<.13f
                    && Math.abs(q[1]-pendingY)<.13f
                    && ((c==null&&pendingColors==null)||(c!=null&&pendingColors!=null&&distance(c,pendingColors)<.30));
            pendingCount=consecutive?pendingCount+1:1;
            pendingIndex=index;pendingX=q[0];pendingY=q[1];pendingColors=c;
            if(pendingCount<3)return -1;
        }
        resetPending();
        x=q[0];y=q[1];width=q[4];last=t;
        if(c!=null){
            if(reference==null){reference=c.clone();recent=c.clone();}
            // The initial appearance never drifts toward a different person's clothes.
            else if(distance(reference,c)<.24 && distance(recent,c)<.24)
                for(int k=0;k<recent.length;k++)recent[k]=.96f*recent[k]+.04f*c[k];
        }
        return best;
    }
    private void resetPending(){pendingCount=0;pendingIndex=-2;pendingColors=null;}
    private static double distance(float[] a,float[] b){
        double common=0;
        for(int i=0;i<a.length;i++)common+=Math.min(a[i],b[i]);
        return Math.max(0,1-common);
    }
}
