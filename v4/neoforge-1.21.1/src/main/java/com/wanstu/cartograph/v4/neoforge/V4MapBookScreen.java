package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;

/** Physical atlas page reader. The ordinary M map is deliberately independent.
 * Reuses the real observed raster renderer, never changes collection coverage. */
final class V4MapBookScreen extends Screen {
    private final V4MapSession session;
    private final int originX,originZ,count;
    private int page;
    private final net.minecraft.world.InteractionHand hand;
    private final V4BookAnnotations annotations=new V4BookAnnotations();
    private Button previous,next;
    private List<RegionPageStore.Key> keys;
    V4MapBookScreen(V4MapSession session,int originX,int originZ,int count,net.minecraft.world.InteractionHand hand){
        super(Component.translatable("item.cartograph_v4_dev.map_book"));
        this.hand=hand;this.session=session;this.originX=originX;this.originZ=originZ;this.count=MapBookPageLayout.clampPages(count);
        keys=MapBookPageLayout.renderKeys(originX,originZ,0);
    }
    @Override public boolean isPauseScreen(){return false;}
    private boolean settingsAllowed(){
        return minecraft!=null&&minecraft.getSingleplayerServer()!=null&&minecraft.player!=null&&
            minecraft.getSingleplayerServer().isSingleplayerOwner(minecraft.player.getGameProfile())&&V4BookConfig.SPEC.isLoaded();
    }
    private MapBookReaderLayout layout(){return MapBookReaderLayout.of(width,height,settingsAllowed());}
    @Override protected void init(){
        var l=layout();
        previous=button(l.previous(),Component.literal("<"),b->turn(-1));
        next=button(l.next(),Component.literal(">"),b->turn(1));
        button(l.settings(),Component.translatable("cartograph_v4.book.settings"),b->minecraft.setScreen(new V4BookConfigScreen(this,session)));
        updateButtons();
    }
    private Button button(MapHudLayout.Rect r,Component title,Button.OnPress press){
        return r.w()==0?null:addRenderableWidget(new V4UiButton(r.x(),r.y(),r.w(),r.h(),title,press));
    }
    private void updateButtons(){if(previous!=null)previous.active=page>0;if(next!=null)next.active=page+1<count;}
    private void turn(int delta){
        int target=Math.max(0,Math.min(count-1,page+delta));
        if(page==target)return;
        page=target;keys=MapBookPageLayout.renderKeys(originX,originZ,page);updateButtons();
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_S&&settingsAllowed()){minecraft.setScreen(new V4BookConfigScreen(this,session));return true;}
        if(key==GLFW.GLFW_KEY_LEFT){turn(-1);return true;}
        if(key==GLFW.GLFW_KEY_RIGHT){turn(1);return true;}
        return super.keyPressed(key,scan,mods);
    }
    java.util.concurrent.CompletableFuture<MarkerStore.Snapshot> createMarker(MapBookAnnotations.Block block,String name,String description,MarkerStore.Icon icon,int color,MarkerStore.Category category,boolean glow){
        return V4BookMarkerAction.create(minecraft.getSingleplayerServer(),minecraft.player.getUUID(),hand,session.dimension,originX,originZ,page,block.x(),block.z(),name,description,icon,color,category,glow);
    }
    java.util.concurrent.CompletableFuture<MarkerStore.Snapshot> changeMarker(MarkerStore.Marker original,MarkerStore.Change change){
        return V4BookMarkerAction.change(minecraft.getSingleplayerServer(),minecraft.player.getUUID(),hand,session.dimension,originX,originZ,page,original,change);
    }
    void upgradeMarker(java.util.UUID id){
        V4BookGlowAction.request(minecraft.getSingleplayerServer(),minecraft.player.getUUID(),hand,session.dimension,originX,originZ,id);
    }
    boolean glowing(java.util.UUID id){
        return minecraft!=null&&minecraft.player!=null&&MapBookData.glow(minecraft.player.getItemInHand(hand)).markers().contains(id);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==1&&minecraft!=null&&minecraft.player!=null){
            var aperture=layout().page();
            if(!aperture.contains(x,y))return super.mouseClicked(x,y,button);
            var marker=annotations.hit(x,y);
            if(marker!=null){
                if(session.markers.snapshot!=null){
                    for(var existing:session.markers.snapshot.active())if(existing.id().equals(marker)&&V4BookMarkerAction.allowed(minecraft.player.getItemInHand(hand),session.dimension,originX,originZ,page,existing.x(),existing.z())){
                        minecraft.setScreen(new V4BookMarkerEditor(this,session,new MapBookAnnotations.Block(existing.x(),existing.z()),existing));break;
                    }
                }
                return true;
            }
            var block=MapBookAnnotations.blockAt(MapBookPageLayout.bounds(originX,originZ,page),aperture.x(),aperture.y(),aperture.w(),x,y);
            if(block!=null){
                var held=minecraft.player.getItemInHand(hand);
                if(V4BookMarkerAction.allowed(held,session.dimension,originX,originZ,page,block.x(),block.z())){
                    minecraft.setScreen(new V4BookMarkerEditor(this,session,block));
                }else minecraft.player.displayClientMessage(Component.translatable("cartograph_v4.book.marker_unpaid"),true);
                return true;
            }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partialTick){
        g.fill(0,0,width,height,V4UiTheme.color(MapUiPalette.Role.BACKGROUND));
        var l=layout();
        g.fill(0,0,width,Math.min(height,l.headerHeight()),V4UiTheme.color(MapUiPalette.Role.HEADER));
        g.fill(0,Math.min(height,l.footerTop()),width,height,V4UiTheme.color(MapUiPalette.Role.PANEL));
        if(minecraft==null||minecraft.level==null||!session.dimension.equals(minecraft.level.dimension().location().toString())||
            session.io!=CartographV4Dev.localPresentation(minecraft.getSingleplayerServer()))return;
        int side=l.page().w();
        if(side<16){for(var widget:renderables)widget.render(g,mouseX,mouseY,partialTick);return;}
        int x=l.page().x(),y=l.page().y();
        var b=MapBookPageLayout.bounds(originX,originZ,page);
        double cx=b.minX()+64.,cz=b.minZ()+64.,scale=side/128.;
        // Map renderer projects around the full logical screen center. Pose
        // offset aligns that center exactly with the square page aperture.
        var camera=new MapCamera(cx,64,cz,scale,0,90);
        var projection=new MapProjection(camera);
        g.fill(x-3,y-3,x+side+3,y+side+3,V4UiTheme.color(MapUiPalette.Role.PAPER_FRAME));
        g.fill(x,y,x+side,y+side,V4UiTheme.color(MapUiPalette.Role.PANEL));
        CartographV4Dev.mapViewport(session.dimension,ArchiveFocus.fromView(cx,cz,keys));
        var book=minecraft.player==null?net.minecraft.world.item.ItemStack.EMPTY:minecraft.player.getItemInHand(hand);
        boolean validBook=false;
        long inked=0;
        long colored=0;
        java.util.Set<java.util.UUID> glowing=java.util.Set.of();
        if(book.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.dimension(book).equals(session.dimension)&&
            MapBookData.originPageX(book)==originX&&MapBookData.originPageZ(book)==originZ&&page<MapBookData.pages(book)){
            validBook=true;inked=MapBookData.ink(book).pageMask(page);colored=MapBookData.colorMask(book,page);glowing=MapBookData.glow(book).markers();
        }
        session.prepareBook(keys,colored);
        g.flush();g.enableScissor(x,y,x+side,y+side);g.pose().pushPose();
        try{
            g.pose().translate(x+side/2.-width/2.,y+side/2.-height/2.,0);
            session.draw(g,keys,camera,projection,width,height,new MapHudLayout(width,height,false));
            g.flush();
        }finally{g.pose().popPose();g.disableScissor();}
        g.enableScissor(x,y,x+side,y+side);
        try{annotations.draw(g,font,session,b,x,y,side,inked,glowing);g.flush();}
        finally{g.disableScissor();}
        V4BookInkMask.draw(g,x,y,side,inked);
        if(validBook)V4BookPosition.draw(g,book,minecraft.player,b,x,y,side);
        g.renderOutline(x-2,y-2,side+4,side+4,V4UiTheme.color(MapUiPalette.Role.PAPER_EDGE));
        var progress=l.progress();
        if(progress.w()>0){
            int px=progress.x(),py=progress.y(),pw=progress.w();
            g.fill(px,py,px+pw,py+4,V4UiTheme.color(MapUiPalette.Role.TRACK));
            g.fill(px,py,px+MapUiPalette.progress(pw,Long.bitCount(inked),64),py+4,V4UiTheme.color(MapUiPalette.Role.SURVEY));
            g.fill(px,py,px+MapUiPalette.progress(pw,Long.bitCount(colored),64),py+4,V4UiTheme.color(MapUiPalette.Role.COLOR));
        }
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.title_dimension",title,session.dimension),width/2,8,V4UiTheme.color(MapUiPalette.Role.TEXT));
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.coordinates",b.minX(),b.minZ(),b.maxX(),b.maxZ()),width/2,20,V4UiTheme.color(MapUiPalette.Role.MUTED));
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.inked",Long.bitCount(inked),64,Long.bitCount(colored)),width/2,l.coverageY(),V4UiTheme.color(MapUiPalette.Role.MUTED));
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.page",page+1,count),width/2,l.pageTextY(),V4UiTheme.color(MapUiPalette.Role.TEXT));
        if(validBook&&l.resources().w()>0){
            String[] amounts={Component.translatable("cartograph_v4.book.ui_ink",MapBookData.inkDisplay(book)).getString(),
                Component.translatable("cartograph_v4.book.ui_pigment",MapBookData.pigmentDisplay(book)).getString(),
                Component.translatable("cartograph_v4.book.ui_glow",MapBookData.glowDisplay(book)).getString()};
            var r=l.resources();int left=r.x(),top=r.y(),cardWidth=r.w();
            g.fill(left,top,left+cardWidth,top+r.h(),V4UiTheme.color(MapUiPalette.Role.PANEL));
            g.renderOutline(left,top,cardWidth,r.h(),V4UiTheme.color(MapUiPalette.Role.BORDER));
            if(r.h()==16){
                int hovered=-1;
                for(int i=0;i<amounts.length;i++){
                    int start=left+i*cardWidth/3,end=left+(i+1)*cardWidth/3;
                    g.drawString(font,font.plainSubstrByWidth(amounts[i],Math.max(1,end-start-8)),start+4,top+4,V4UiTheme.color(MapUiPalette.Role.TEXT));
                    if(i>0)g.fill(start,top+3,start+1,top+13,V4UiTheme.color(MapUiPalette.Role.BORDER));
                    if(mouseX>=start&&mouseX<end&&mouseY>=top&&mouseY<top+r.h())hovered=i;
                }
                if(hovered>=0)g.renderTooltip(font,Component.literal(amounts[hovered]),mouseX,mouseY);
            }else{
                g.drawString(font,Component.translatable("cartograph_v4.book.ui_resources"),left+6,top+6,V4UiTheme.color(MapUiPalette.Role.ACCENT));
                g.fill(left+6,top+19,left+cardWidth-6,top+20,V4UiTheme.color(MapUiPalette.Role.BORDER));
                for(int i=0;i<amounts.length;i++)g.drawString(font,font.plainSubstrByWidth(amounts[i],cardWidth-12),left+6,top+28+i*20,V4UiTheme.color(MapUiPalette.Role.TEXT));
            }
        }
        if(l.page().contains(mouseX,mouseY)&&annotations.hit(mouseX,mouseY)!=null)g.renderTooltip(font,Component.translatable("cartograph_v4.book.edit_hint"),mouseX,mouseY);
        for(var widget:renderables)widget.render(g,mouseX,mouseY,partialTick);
    }
    @Override public void removed(){CartographV4Dev.clearMapViewport();super.removed();}
}
