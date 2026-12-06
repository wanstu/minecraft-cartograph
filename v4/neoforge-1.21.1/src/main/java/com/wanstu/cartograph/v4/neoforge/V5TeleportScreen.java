package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapTeleport;
import com.wanstu.cartograph.v4.MapTeleport.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Explicit confirmation of a frozen dimension and coordinates; never teleports on opening. */
final class V5TeleportScreen extends V4AnnotationPanel {
    private static final AtomicInteger REQUESTS=new AtomicInteger();
    private final String dimension;
    private final int initialX,initialY,initialZ;
    private net.minecraft.client.gui.components.EditBox x,y,z;
    private Mode mode;
    private int pendingRequestId=-1;
    private Result result;
    private String error;
    V5TeleportScreen(Screen parent,V4MapScreen map,String dimension,int x,int y,int z,Mode mode){
        super(parent,map::displaySettings,Component.translatable("cartograph_v4.teleport.title"),2);
        this.dimension=dimension;initialX=x;initialY=y;initialZ=z;this.mode=mode;
    }
    private static Component tr(String k,Object... args){return Component.translatable("cartograph_v4.teleport."+k,args);}
    private Component modeLabel(){return tr(mode==Mode.SURFACE?"surface":"exact");}
    @Override void buildFields(){
        x=field(0,0,3,"x",12,x==null?Integer.toString(initialX):x.getValue());
        y=field(0,1,3,"y",12,y==null?Integer.toString(initialY):y.getValue());
        z=field(0,2,3,"z",12,z==null?Integer.toString(initialZ):z.getValue());
        button(1,0,1,modeLabel(),b->{if(!waiting()){mode=mode==Mode.SURFACE?Mode.EXACT:Mode.SURFACE;b.setMessage(modeLabel());error=null;result=null;}});
        button(-1,0,2,tr("confirm"),b->submit());
        button(-1,1,2,label("cancel"),b->onClose());
    }
    private void submit(){
        if(waiting())return;
        if(minecraft.player==null||minecraft.getConnection()==null){error=tr("unavailable").getString();return;}
        try{
            int requestId=REQUESTS.updateAndGet(v->v==Integer.MAX_VALUE?1:v+1);
            var packet=new V5TeleportProtocol.Request(requestId,dimension,Integer.parseInt(x.getValue()),mode==Mode.EXACT?Integer.parseInt(y.getValue()):0,Integer.parseInt(z.getValue()),mode);
            error=null;result=null;pendingRequestId=requestId;
            PacketDistributor.sendToServer(packet);
        }catch(IllegalArgumentException ex){error=tr("invalid").getString();}
    }
    void accept(int requestId,Result result){
        if(requestId!=pendingRequestId)return;
        pendingRequestId=-1;this.result=result;
        if(result==Result.SUCCESS){
            if(minecraft.player!=null)minecraft.player.displayClientMessage(tr("success"),true);
            minecraft.setScreen(null);
        }else error=tr(result.name().toLowerCase(Locale.ROOT)).getString();
    }
    @Override boolean waiting(){return pendingRequestId>0;}
    @Override boolean hasError(){return error!=null;}
    @Override String status(){return waiting()?tr("pending").getString():error!=null?error:tr("hint").getString()+" · "+dimension;}
}
