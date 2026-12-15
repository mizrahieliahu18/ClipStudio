package com.derashtudio.locallab;
/** A book comparison uses exactly one pinned model throughout its lifetime. */
final class BookEngine {
 static final String SMALL="bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942";
 static final String LARGE="e08a5098918c6615e1a84fbe714637237bfdc832e17761bdde4bb65878eb17c9";
 static int index(String sha){if(SMALL.equals(sha))return 0;if(LARGE.equals(sha))return 1;throw new IllegalArgumentException("Modelo del proyecto incompatible");}
 static String sha(int i){if(i==0)return SMALL;if(i==1)return LARGE;throw new IllegalArgumentException("Modelo no admitido");}
 static String label(int i){return i==0?"Hy-MT3 1.8B":i==1?"Hy-MT3 7B":"Modelo no admitido";}
 static int validate(String sha,String mode){
  int i=index(sha);
  if(!BookInput.RAW.equals(mode)&&!BookInput.NORMAL.equals(mode))throw new IllegalArgumentException("Modo de entrada incompatible");
  if(i==1&&!BookInput.NORMAL.equals(mode))throw new IllegalArgumentException("La prueba 7B requiere modo normalizado");
  return i;
 }
 private BookEngine(){}
}
