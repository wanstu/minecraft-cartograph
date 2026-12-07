package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.IntConsumer;

/** Shared RGB picker with exact hex entry and a compact swatch palette. */
final class V5ColorPicker extends V4ScaledScreen {
    private static final int[] COLORS={0xffcc55,0xffffff,0x72b9e8,0x76c78a,0xec7373,0xc1a1ed,0xe9a15a,0x55c8ba,0xd98eb2,0xa5b5c8,0xd7d3a1,0x8e9be8,0x8cba91,0xe18a63,0x7b9caa,0xb98dce,0x56616f,0x303943,0x9a8067,0x343f33};
    private final Screen parent;
    private final IntConsumer apply;
    private int selected,gridCell=24,gridGap=3,gridTop=70;
    private EditBox hex;
    private net.minecraft.client.gui.components.Button confirm;
    private boolean valid;
    V5ColorPicker(Screen parent,java.util.function.Supplier<MapDisplaySettings> settings,int initial,IntConsumer apply){
        super(settings,Component.translatable("cartograph_v4.color.title"));this.parent=parent;this.selected=initial&0xffffff;this.apply=apply;
    }
    private static Component tr(String key){return Component.translatable("cartograph_v4.color."+key);}
    private static String format(int c){return String.format(Locale.ROOT,"#%06X",c&0xffffff);}
    private void setColor(int color){selected=color&0xffffff;if(hex!=null)hex.setValue(format(selected));validate();}
    private void validate(){
        if(hex==null)return;String value=hex.getValue().strip();
        try{
            String raw=value.startsWith("#")?value.substring(1):value;
            if(raw.length()!=6||!raw.matches("[0-9a-fA-F]{6}"))throw new IllegalArgumentException();
            selected=Integer.parseInt(raw,16);valid=true;
        }catch(RuntimeException e){valid=false;}
        if(confirm!=null)confirm.active=valid;
    }
    @Override protected void initUi(){
        int panel=Math.max(1,Math.min(280,ui.width()-8)),left=(ui.width()-panel)/2,x=left+8;
        hex=addRenderableWidget(new V5TextField(font,x,38,Math.max(1,panel-82),20,tr("hex")));
        hex.setMaxLength(7);hex.setValue(format(selected));hex.setResponder(v->validate());
        gridGap=3;gridTop=70;gridCell=Math.min(24,Math.max(8,Math.min((panel-16-4*gridGap)/5,(ui.height()-38-gridTop-3*gridGap-4)/4)));
        int cols=5,cell=gridCell,gap=gridGap,top=gridTop;
        for(int i=0;i<COLORS.length;i++){
            final int color=COLORS[i],index=i;
            int bx=x+(i%cols)*(cell+gap),by=top+(i/cols)*(cell+gap);
            addRenderableWidget(V4UiButton.at(Component.literal(" "),b->setColor(color),bx,by,cell,cell));
        }
        int footer=ui.height()-38,half=Math.max(1,(panel-20)/2);
        confirm=addRenderableWidget(V4UiButton.at(tr("apply"),b->{validate();if(valid){apply.accept(selected);onClose();}},left+8,footer,half,22));
        addRenderableWidget(V4UiButton.at(tr("cancel"),b->onClose(),left+12+half,footer,half,22));
        validate();
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void backdrop(GuiGraphics g,float partial){
        if(parent.width==width&&parent.height==height){parent.render(g,-10000,-10000,partial);g.flush();}
        else g.fill(0,0,width,height,V5MapChrome.color(MapUiPalette.Role.BACKGROUND));
        g.pose().pushPose();try{g.pose().translate(0,0,250);g.fill(0,0,width,height,0x99111920);g.flush();}finally{g.pose().popPose();}
    }
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        int panel=Math.max(1,Math.min(280,ui.width()-8)),left=(ui.width()-panel)/2;
        V5MapChrome.surface(g,new MapHudLayout.Rect(left,4,panel,Math.max(1,ui.height()-8)),V5MapChrome.current());
        V5MapChrome.text(g,font,title.getString(),left+8,12,panel-16,V5MapChrome.current().ink());
        super.renderUi(g,mx,my,partial);
        int x=left+panel-58,y=38;
        g.fill(x+1,y+1,x+58,y+19,0xff000000|selected);g.renderOutline(x,y,58,20,V5MapChrome.color(MapUiPalette.Role.BORDER));
        int cols=5,cell=gridCell,gap=gridGap,top=gridTop;
        for(int i=0;i<COLORS.length;i++){
            int bx=left+8+(i%cols)*(cell+gap),by=top+(i/cols)*(cell+gap);
            g.fill(bx+3,by+3,bx+cell-3,by+cell-3,0xff000000|COLORS[i]);
            g.renderOutline(bx+2,by+2,cell-4,cell-4,COLORS[i]==selected?V5MapChrome.color(MapUiPalette.Role.ACCENT):V5MapChrome.color(MapUiPalette.Role.BORDER));
        }
        String value=format(selected);g.drawString(font,value,left+8,64,V5MapChrome.color(MapUiPalette.Role.TEXT),false);
    }
}
