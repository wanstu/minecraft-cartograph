package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapBookResourceRules;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import java.util.concurrent.CompletableFuture;

/** Local world-owner editor. Draft values are not applied before Save. */
final class V4BookConfigScreen extends V4AnnotationPanel {
    private final V4BookConfig.Snapshot expected;
    private final MapBookResourceRules[] initial;
    private final EditBox[] input=new EditBox[3],cost=new EditBox[3];
    private final boolean[] permanent=new boolean[3];
    private static final String[] RESOURCES={"ink","pigment","glow"};
    private CompletableFuture<V4BookConfig.Snapshot> pending;
    private String error;
    V4BookConfigScreen(V4MapBookScreen parent,V4MapSession session){
        super(parent,()->session.display,Component.translatable("cartograph_v4.book.settings"),6);
        expected=V4BookConfig.snapshot();initial=new MapBookResourceRules[]{expected.ink(),expected.pigment(),expected.glow()};
        for(int i=0;i<3;i++)permanent[i]=initial[i].permanent();
    }
    private static String decimal(int value){return value/10+"."+value%10;}
    static int tenths(String value){
        int n=new java.math.BigDecimal(value.strip()).movePointRight(1).intValueExact();
        if(n<1||n>100)throw new IllegalArgumentException("Multiplier out of range");
        return n;
    }
    private Component mode(int i){return Component.translatable("cartograph_v4.book.mode."+RESOURCES[i],Component.translatable(permanent[i]?"cartograph_v4.book.permanent":"cartograph_v4.book.finite"));}
    @Override void buildFields(){
        for(int i=0;i<3;i++){
            final int at=i;
            input[i]=field(i*2,0,2,"book_"+RESOURCES[i]+"_input",5,input[i]==null?decimal(initial[i].inputTenths()):input[i].getValue());
            cost[i]=field(i*2,1,2,"book_"+RESOURCES[i]+"_cost",5,cost[i]==null?decimal(initial[i].costTenths()):cost[i].getValue());
            button(i*2+1,0,1,mode(i),b->{permanent[at]=!permanent[at];b.setMessage(mode(at));});
        }
        button(-1,0,2,label("save"),b->save());button(-1,1,2,label("cancel"),b->onClose());
    }
    private void save(){
        if(waiting())return;
        try{
            var rules=new MapBookResourceRules[3];
            for(int i=0;i<3;i++)rules[i]=new MapBookResourceRules(initial[i].baseRefillUnits(),tenths(input[i].getValue()),tenths(cost[i].getValue()),permanent[i]);
            if(minecraft.player==null)throw new IllegalStateException("No player");
            pending=V4BookConfig.update(minecraft.getSingleplayerServer(),minecraft.player.getUUID(),expected,new V4BookConfig.Snapshot(rules[0],rules[1],rules[2]));error=null;
        }catch(RuntimeException ex){error=Component.translatable("cartograph_v4.book.settings_invalid").getString();}
    }
    @Override public void tick(){
        if(pending==null||!pending.isDone())return;
        try{pending.join();pending=null;minecraft.setScreen(parent);}
        catch(RuntimeException ex){pending=null;error=Component.translatable("cartograph_v4.book.settings_failed").getString();}
    }
    @Override boolean waiting(){return pending!=null;}
    @Override boolean hasError(){return error!=null;}
    @Override String status(){return waiting()?label("saving").getString():error!=null?error:Component.translatable("cartograph_v4.book.settings_range").getString();}
}
