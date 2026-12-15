package com.derashtudio.locallab;
import java.util.concurrent.atomic.AtomicBoolean;
/** One owner across the fixture and book service. Never release another owner's engine. */
final class EngineGate {
 private static final AtomicBoolean busy=new AtomicBoolean();
 static boolean acquire(){return busy.compareAndSet(false,true);}
 static boolean busy(){return busy.get();}
 static void release(){busy.set(false);}
 private EngineGate(){}
}
