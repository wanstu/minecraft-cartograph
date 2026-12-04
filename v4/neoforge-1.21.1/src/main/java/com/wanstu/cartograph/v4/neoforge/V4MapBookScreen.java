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
    private int pageSide(){return Math.min(width-24,height-(width<370&&settingsAllowed()&&height>=128?112:84));}
    @Override protected void init(){
        previous=addRenderableWidget(Button.builder(Component.literal("<"),b->turn(-1)).bounds(width/2-82,height-28,32,20).build());
        next=addRenderableWidget(Button.builder(Component.literal(">"),b->turn(1)).bounds(width/2+50,height-28,32,20).build());
        if(settingsAllowed()&&width>=100&&height>=128)
            addRenderableWidget(Button.builder(Component.translatable("cartograph_v4.book.settings"),b->minecraft.setScreen(new V4BookConfigScreen(this,session))).bounds(width>=370?4:width/2-39,width>=370?height-28:30,78,20).build());
        updateButtons();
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
            var marker=annotations.hit(x,y);
            if(marker!=null){
                if(session.markers.snapshot!=null){
                    for(var existing:session.markers.snapshot.active())if(existing.id().equals(marker)&&V4BookMarkerAction.allowed(minecraft.player.getItemInHand(hand),session.dimension,originX,originZ,page,existing.x(),existing.z())){
                        minecraft.setScreen(new V4BookMarkerEditor(this,session,new MapBookAnnotations.Block(existing.x(),existing.z()),existing));break;
                    }
                }
                return true;
            }
            int side=pageSide();
            var block=MapBookAnnotations.blockAt(MapBookPageLayout.bounds(originX,originZ,page),(width-side)/2,(height-side)/2-4,side,x,y);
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
        g.fill(0,0,width,height,0xff292b2d);
        if(minecraft==null||minecraft.level==null||!session.dimension.equals(minecraft.level.dimension().location().toString())||
            session.io!=CartographV4Dev.localPresentation(minecraft.getSingleplayerServer()))return;
        int side=pageSide();
        if(side<16){for(var widget:renderables)widget.render(g,mouseX,mouseY,partialTick);return;}
        int x=(width-side)/2,y=(height-side)/2-4;
        var b=MapBookPageLayout.bounds(originX,originZ,page);
        double cx=b.minX()+64.,cz=b.minZ()+64.,scale=side/128.;
        // Map renderer projects around the full logical screen center. Pose
        // offset aligns that center exactly with the square page aperture.
        var camera=new MapCamera(cx,64,cz,scale,0,90);
        var projection=new MapProjection(camera);
        g.fill(x-3,y-3,x+side+3,y+side+3,0xffbba681);
        g.fill(x,y,x+side,y+side,0xff34393d);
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
        var coverage=session.coverageStatus(keys);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.title_dimension",title,session.dimension),width/2,8,0xffecdcb8);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.coordinates",b.minX(),b.minZ(),b.maxX(),b.maxZ()),width/2,20,0xffbfb9ad);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.inked",Long.bitCount(inked),64,Long.bitCount(colored)),width/2,y+side+5,0xffc1d2cd);
        g.drawCenteredString(font,Component.translatable("cartograph_v4.book.page",page+1,count),width/2,height-22,0xffecdcb8);
        if(annotations.hit(mouseX,mouseY)!=null)g.renderTooltip(font,Component.translatable("cartograph_v4.book.edit_hint"),mouseX,mouseY);
        for(var widget:renderables)widget.render(g,mouseX,mouseY,partialTick);
    }
    @Override public void removed(){CartographV4Dev.clearMapViewport();super.removed();}
}
