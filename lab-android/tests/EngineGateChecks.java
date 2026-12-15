package com.derashtudio.locallab;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class EngineGateChecks{
 public static void main(String[] args)throws Exception{
  ExecutorService pool=Executors.newFixedThreadPool(12);
  try{
   for(int round=0;round<100;round++){
    CountDownLatch go=new CountDownLatch(1),attempts=new CountDownLatch(12);AtomicInteger acquired=new AtomicInteger();
    for(int i=0;i<12;i++)pool.submit(()->{try{go.await();if(EngineGate.acquire())acquired.incrementAndGet();}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{attempts.countDown();}});
    go.countDown();if(!attempts.await(10,TimeUnit.SECONDS)||acquired.get()!=1||!EngineGate.busy())throw new AssertionError("Exclusive engine ownership");
    EngineGate.release();if(EngineGate.busy())throw new AssertionError("Engine not released");
   }
  }finally{pool.shutdownNow();}
  System.out.println("100 rounds of concurrent engine ownership passed");
 }
}
