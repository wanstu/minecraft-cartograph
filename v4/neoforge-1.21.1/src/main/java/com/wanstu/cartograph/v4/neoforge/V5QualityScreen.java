package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapRenderQuality;
import com.wanstu.cartograph.v4.MapQualityBenchmark;
import com.wanstu.cartograph.v4.MapRenderQuality.Preset;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Edits a private draft of all 44 values; apply is atomic, cancel discards all edits. */
final class V5QualityScreen extends V4AnnotationPanel {
    private final V4MapSession session;
    private final String[][] draft=new String[Preset.values().length][MapRenderQuality.LEVELS];
    private final String[] modelDraft=new String[Preset.values().length];
    private Preset selected;
    private boolean advanced;
    private String error;
    private final V4MapScreen map;
    private MapQualityBenchmark benchmark;
    V5QualityScreen(V4MapScreen parent,V4MapSession session){
        super(parent,tr("title"),com.wanstu.cartograph.v4.MapQualityEditorLayout.rows(true));this.session=session;this.map=parent;
        var quality=session.display.quality();selected=quality.selected();
        for(var p:Preset.values()){
            modelDraft[p.ordinal()]=Integer.toString(quality.modelPixels(p));
            for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[p.ordinal()][l]=Integer.toString(quality.percent(p,l));
        }
    }
    private static Component tr(String key,Object... args){return Component.translatable("cartograph_v4.quality."+key,args);}
    @Override protected int contentRows(){return com.wanstu.cartograph.v4.MapQualityEditorLayout.rows(advanced);}
    @Override void buildFields(){
        button(0,0,2,tr("benchmark"),b->startBenchmark());
        button(0,1,2,tr("benchmark_results"),b->showResults());
        for(var p:Preset.values()){
            button(1,p.ordinal(),4,Component.literal((p==selected?"✓ ":"")+tr(p.name().toLowerCase(Locale.ROOT)).getString()),b->{selected=p;error=null;rebuildWidgets();});
        }
        int index=selected.ordinal();
        var model=field(2,0,2,"quality_model_pixels",1,modelDraft[index]);
        model.setResponder(v->{modelDraft[index]=v;error=null;clearBenchmark();});
        button(2,1,2,tr("reset_model",MapRenderQuality.defaultModelPixels(selected)),
            b->model.setValue(Integer.toString(MapRenderQuality.defaultModelPixels(selected))));
        button(3,0,1,tr(advanced?"advanced_hide":"advanced_show"),b->{advanced=!advanced;rebuildWidgets();});
        if(advanced)for(int l=0;l<MapRenderQuality.LEVELS;l++){
            final int lod=l;
            var cell=com.wanstu.cartograph.v4.MapQualityEditorLayout.cell(l);
            var input=field(cell.row(),cell.column(),4,"quality_precision_"+(1<<l),3,draft[index][l]);
            input.setResponder(v->{draft[index][lod]=v;error=null;clearBenchmark();});
            button(cell.row(),cell.column()+1,4,tr("reset_compact",MapRenderQuality.defaults(selected,l)),b->input.setValue(Integer.toString(MapRenderQuality.defaults(selected,lod))));
        }
        button(com.wanstu.cartograph.v4.MapQualityEditorLayout.resetRow(advanced),0,2,tr("reset_preset"),b->{modelDraft[index]=Integer.toString(MapRenderQuality.defaultModelPixels(selected));for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[index][l]=Integer.toString(MapRenderQuality.defaults(selected,l));error=null;clearBenchmark();rebuildWidgets();});
        button(com.wanstu.cartograph.v4.MapQualityEditorLayout.resetRow(advanced),1,2,tr("reset_all"),b->{for(var p:Preset.values())modelDraft[p.ordinal()]=Integer.toString(MapRenderQuality.defaultModelPixels(p));for(var p:Preset.values())for(int l=0;l<MapRenderQuality.LEVELS;l++)draft[p.ordinal()][l]=Integer.toString(MapRenderQuality.defaults(p,l));error=null;clearBenchmark();rebuildWidgets();});
        button(-1,0,2,tr("apply"),b->apply());
        button(-1,1,2,label("cancel"),b->onClose());
    }
    private MapRenderQuality validated(){
        var q=MapRenderQuality.defaults().select(selected);
        for(var p:Preset.values()){
            try{q=q.withModelPixels(p,Integer.parseInt(modelDraft[p.ordinal()]));}
            catch(IllegalArgumentException ex){error=tr("invalid_model",tr(p.name().toLowerCase(Locale.ROOT)).getString()).getString();return null;}
        }
        for(var p:Preset.values())for(int l=0;l<MapRenderQuality.LEVELS;l++){
            try{q=q.with(p,l,Integer.parseInt(draft[p.ordinal()][l]));}
            catch(IllegalArgumentException ex){error=tr("invalid",tr(p.name().toLowerCase(Locale.ROOT)).getString(),1<<l).getString();return null;}
        }
        return q;
    }
    private void clearBenchmark(){map.endQualityBenchmark();benchmark=null;}
    private void startBenchmark(){
        var q=validated();if(q==null)return;
        clearBenchmark();error=null;benchmark=map.startQualityBenchmark(q);
    }
    private void showResults(){
        if(benchmark==null){error=tr("benchmark_first").getString();return;}
        if(benchmark.running())return;
        if(benchmark.failure()!=null){error=tr("benchmark_"+benchmark.failure()).getString();return;}
        minecraft.setScreen(new V5QualityResults(this,map,benchmark,p->{selected=p;error=null;}));
    }
    private void apply(){
        var q=validated();if(q==null)return;
        session.display.quality(q);onClose();
    }
    @Override boolean waiting(){return benchmark!=null&&benchmark.running();}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(waiting()&&key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE){clearBenchmark();error=tr("benchmark_cancelled").getString();return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void onClose(){clearBenchmark();super.onClose();}
    @Override public void tick(){if(benchmark!=null&&benchmark.running()){
        if(map.width!=width||map.height!=height)benchmark.abort("changed");
        else benchmark.checkTime(System.nanoTime());
    }}
    @Override public void removed(){if(waiting())clearBenchmark();super.removed();}
    @Override boolean hasError(){return error!=null||benchmark!=null&&benchmark.failure()!=null;}
    @Override String status(){if(error!=null)return error;
        if(benchmark==null)return tr("hint").getString();
        if(benchmark.running())return tr("benchmark_progress_scenes",benchmark.progress(),benchmark.scene()+1,benchmark.sceneCount(),1<<benchmark.lod()).getString();
        if(benchmark.failure()!=null)return tr("benchmark_"+benchmark.failure()).getString();
        return tr("benchmark_done").getString();}
}
