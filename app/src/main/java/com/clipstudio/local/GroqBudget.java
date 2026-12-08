package com.clipstudio.local;

import java.util.ArrayDeque;

/** Conservative rolling token budget. Reserve before calling; replace with measured usage on success. */
final class GroqBudget {
    static final int LIMIT = 7200;
    static final long WINDOW = 61000;
    static int input(String prompt) { return (int)Math.ceil(prompt.length()/2.7) + 100; }
    static int output(String prompt) { return Math.min(3200, LIMIT-input(prompt)); }
    static boolean fits(String prompt) { return output(prompt)>=900; }
    static final class Ticket {
        final long at;
        int amount;
        Ticket(long at,int amount){this.at=at;this.amount=amount;}
    }
    private final ArrayDeque<Ticket> tickets=new ArrayDeque<>();
    private void expire(long now){while(!tickets.isEmpty() && now-tickets.peekFirst().at>=WINDOW)tickets.removeFirst();}
    synchronized long waitMillis(long now,int amount) {
        expire(now);
        if(amount<=0 || amount>LIMIT)throw new IllegalArgumentException("Petición fuera del presupuesto");
        int used=0; for(Ticket t:tickets)used+=t.amount;
        if(used+amount<=LIMIT)return 0;
        for(Ticket t:tickets){used-=t.amount;if(used+amount<=LIMIT)return Math.max(1,t.at+WINDOW-now);}
        return WINDOW;
    }
    synchronized Ticket reserve(long now,int amount) {
        if(waitMillis(now,amount)>0)throw new IllegalStateException("Reserva antes de liberar cuota");
        Ticket t=new Ticket(now,amount);tickets.addLast(t);return t;
    }
    synchronized void actual(Ticket t,int used){if(t!=null && used>0)t.amount=used;}
}
