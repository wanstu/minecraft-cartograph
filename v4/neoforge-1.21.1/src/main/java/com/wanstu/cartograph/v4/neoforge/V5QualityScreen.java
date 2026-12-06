package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapRenderQuality;
import com.wanstu.cartograph.v4.MapRenderQuality.Preset;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Edits a private draft of all 44 values; apply is atomic, cancel discards all edits. */
final class V5QualityScreen extends V4AnnotationPanel {
    private final V4MapSession session;
    private final String[][] draft=new String[Preset.values().length][MapRenderQuality.LEVELS];
    private Preset selected;
    private String error;
    V5QualityScreen(V4MapScreen parent,V4MapSession session){
        super(parent,tr("title"),13);this.session=session;
        var quality=session.display.quality();selected=quality.selected();
        for(var p:Preset.values())for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[p.ordinal()][l]=Integer.toString(quality.percent(p,l));
    }
    private static Component tr(String key,Object... args){return Component.translatable("cartograph_v4.quality."+key,args);}
    @Override void buildFields(){
        for(var p:Preset.values()){
            button(0,p.ordinal(),4,Component.literal((p==selected?"✓ ":"")+tr(p.name().toLowerCase(Locale.ROOT)).getString()),b->{selected=p;error=null;rebuildWidgets();});
        }
        int index=selected.ordinal();
        for(int l=0;l<MapRenderQuality.LEVELS;l++){
            final int lod=l;
            var input=field(l+1,0,2,"quality_precision_"+(1<<l),3,draft[index][l]);
            input.setResponder(v->{draft[index][lod]=v;error=null;});
            button(l+1,1,2,tr("reset_value",MapRenderQuality.defaults(selected,l)),b->input.setValue(Integer.toString(MapRenderQuality.defaults(selected,lod))));
        }
        button(12,0,2,tr("reset_preset"),b->{for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[index][l]=Integer.toString(MapRenderQuality.defaults(selected,l));error=null;rebuildWidgets();});
        button(12,1,2,tr("reset_all"),b->{for(var p:Preset.values())for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[p.ordinal()][l]=Integer.toString(MapRenderQuality.defaults(p,l));error=null;rebuildWidgets();});
        button(-1,0,2,tr("apply"),b->apply());
        button(-1,1,2,label("cancel"),b->onClose());
    }
    private void apply(){
        var q=MapRenderQuality.defaults().select(selected);
        for(var p:Preset.values())for(int l=0;l<MapRenderQuality.LEVELS;l++){
            try{q=q.with(p,l,Integer.parseInt(draft[p.ordinal()][l]));}
            catch(IllegalArgumentException ex){error=tr("invalid",tr(p.name().toLowerCase(Locale.ROOT)).getString(),1<<l).getString();return;}
        }
        session.display.quality(q);onClose();
    }
    @Override boolean waiting(){return false;}
    @Override boolean hasError(){return error!=null;}
    @Override String status(){return error!=null?error:tr("hint").getString();}
}
