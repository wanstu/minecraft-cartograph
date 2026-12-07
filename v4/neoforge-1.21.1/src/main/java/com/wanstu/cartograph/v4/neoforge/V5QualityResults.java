package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.Locale;
import java.util.function.Consumer;

/** Read-only comparison. Selecting the recommendation only changes the editor draft. */
final class V5QualityResults extends V4ScaledScreen {
    private final V5QualityScreen parent;
    private final MapQualityBenchmark benchmark;
    private final Consumer<MapRenderQuality.Preset> choose;
    private int left,panel,top;
    V5QualityResults(V5QualityScreen parent,V4MapScreen map,MapQualityBenchmark benchmark,Consumer<MapRenderQuality.Preset> choose){
        super(map,tr("benchmark_results"));this.parent=parent;this.benchmark=benchmark;this.choose=choose;
    }
    private static Component tr(String k,Object... args){return Component.translatable("cartograph_v4.quality."+k,args);}
    private static String preset(MapRenderQuality.Preset p){return tr(p.name().toLowerCase(Locale.ROOT)).getString();}
    private static String ms(long nanos){return String.format(Locale.ROOT,"%.1f",nanos/1_000_000.);}
    private static String range(int a,int b){return a==b?Integer.toString(a):a+"–"+b;}
    @Override protected void initUi(){
        panel=Math.min(310,Math.max(1,ui.width()-8));left=(ui.width()-panel)/2;top=Math.max(2,(ui.height()-172)/2);
        int x=left+6,w=panel-12,y=top+146,half=(w-4)/2;
        var recommended=benchmark.recommended();
        var apply=addRenderableWidget(V4UiButton.at(tr("benchmark_choose"),b->{recommended.ifPresent(m->choose.accept(m.preset()));onClose();},x,y,half,20));
        apply.active=recommended.isPresent();
        addRenderableWidget(V4UiButton.at(V4AnnotationPanel.label("cancel"),b->onClose(),x+half+4,y,w-half-4,20));
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        var c=V5MapChrome.current();
        V5MapChrome.surface(g,new MapHudLayout.Rect(left,top,panel,172),c);
        var r=benchmark.recommended();
        V5MapChrome.text(g,font,title.getString(),left+6,top+7,panel-12,c.ink());
        V5MapChrome.text(g,font,tr("benchmark_scope_scenes",benchmark.sceneCount()).getString(),left+6,top+20,panel-12,c.muted());
        int y=top+35;
        for(var m:benchmark.summaries()){
            boolean selected=r.isPresent()&&r.get().preset()==m.preset();
            if(selected)V5MapChrome.inset(g,new MapHudLayout.Rect(left+4,y-2,panel-8,17),c.soft());
            V5MapChrome.text(g,font,tr("benchmark_row_models",preset(m.preset()),range(1<<m.minLod(),1<<m.maxLod()),range(m.minPercent(),m.maxPercent()),ms(m.median()),ms(m.p90())).getString(),
                left+8,y,panel-16,selected?c.accent():c.ink());y+=19;
        }
        if(r.isPresent()){
            var m=r.get();
            V5MapChrome.text(g,font,tr(m.p90()<=MapQualityBenchmark.TARGET_NANOS?"benchmark_recommend":"benchmark_slow",preset(m.preset())).getString(),left+6,top+116,panel-12,c.accent());
            V5MapChrome.text(g,font,tr("benchmark_draft").getString(),left+6,top+129,panel-12,c.muted());
        }
        super.renderUi(g,mx,my,partial);
    }
}
