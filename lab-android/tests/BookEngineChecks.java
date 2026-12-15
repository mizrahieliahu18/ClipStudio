package com.derashtudio.locallab;
public final class BookEngineChecks{
 public static void main(String[] args){
  if(BookEngine.validate(BookEngine.SMALL,BookInput.RAW)!=0||BookEngine.validate(BookEngine.SMALL,BookInput.NORMAL)!=0||BookEngine.validate(BookEngine.LARGE,BookInput.NORMAL)!=1)throw new AssertionError("valid combinations");
  if(!BookEngine.sha(0).equals(BookEngine.SMALL)||!BookEngine.sha(1).equals(BookEngine.LARGE))throw new AssertionError("pinned hashes");
  int rejected=0;
  for(String[] v:new String[][]{{"unknown",BookInput.NORMAL},{BookEngine.SMALL,"unknown"},{BookEngine.LARGE,BookInput.RAW}})try{BookEngine.validate(v[0],v[1]);}catch(IllegalArgumentException e){rejected++;}
  if(rejected!=3)throw new AssertionError("reject invalid model/policy");
  System.out.println("8 pinned book engine checks passed");
 }
}
