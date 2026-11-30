package com.clipstudio.local;
import java.util.*;
public class ClipSelectorChecks {
    public static void main(String[] args){
        List<Captions.Cue> speech=Arrays.asList(
            new Captions.Cue(0,3,"y de eso estamos hablando"),
            new Captions.Cue(4,10,"¿Qué aprendemos de esta historia?"),
            new Captions.Cue(10,19,"Una persona ayudó a su vecino sin esperar recibir nada a cambio."),
            new Captions.Cue(19,31,"Por eso debemos aprender a dar sin esperar una recompensa."),
            new Captions.Cue(31,39,"y que lo que tenemos que"),
            new Captions.Cue(39,50,"hacer es otra cosa completamente distinta."));
        List<ClipSelector.Moment> candidates=ClipSelector.candidates(speech,50,30);
        if(candidates.isEmpty())throw new AssertionError("no moment");
        for(ClipSelector.Moment m:candidates)if(m.end-m.start>30||ClipSelector.weakEnd(m.text))throw new AssertionError("invalid cut");
        List<ClipSelector.Moment> picks=ClipSelector.select(candidates,1);
        if(picks.size()!=1)throw new AssertionError("count");
        List<Captions.Cue> readable=Captions.readable(Collections.singletonList(new Captions.Cue(0,8,"Una frase demasiado larga para aparecer completa sobre el video sin perder legibilidad en la pantalla")));
        if(readable.size()<2||Math.abs(readable.get(readable.size()-1).end-8)>.001)throw new AssertionError("caption splitting");
        System.out.println("Clip boundaries and readable captions passed");
    }
}
