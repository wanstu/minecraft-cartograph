package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.reflect.*;
import java.util.*;

/** QA-only V5 native-client acceptance. Compiled into a disposable instrumented JAR, never a release. */
@EventBusSubscriber(modid="cartograph_v4_dev",value=Dist.CLIENT)
final class V5AcceptanceQa {
    private static final Logger LOG=LoggerFactory.getLogger("cartograph.v5.qa");
    private static final long TIMEOUT=480_000_000_000L;
    private static long started;
    private static int stage=-1,stageTicks,stable;
    private static V4MapScreen map;
    private static MapCamera benchmarkOrigin;
    private static MapRenderQuality benchmarkOriginalQuality;
    private static V4MapSession session;
    private static volatile ItemStack originalHand;
    private static volatile boolean bookReady;
    private static int targetX,targetZ,teleportY;
    private static boolean bookUseRequested;
    private static int originalGuiScale;
    private static double originalMapUi;
    private static void checkWidgetBounds(V4ScaledScreen screen){
        var ui=screen.ui;
        for(var child:screen.children())if(child instanceof AbstractWidget w&&w.visible){
            check(w.getX()>=0&&w.getY()>=0&&w.getX()+w.getWidth()<=ui.width()&&w.getY()+w.getHeight()<=ui.height(),
                "widget outside "+ui.width()+"x"+ui.height()+": "+w.getMessage().getString());
        }
    }
    private static void chooseCamera(V4MapScreen map,MapCamera camera)throws Exception{
        Method m=V4MapScreen.class.getDeclaredMethod("setCamera",MapCamera.class);m.setAccessible(true);m.invoke(map,camera);
    }
    private static Object drawnQaMarker()throws Exception{
        for(Object d:field(map,"drawnMarkers",List.class)){
            MarkerStore.Marker m=field(d,"marker",MarkerStore.Marker.class);
            if(m.id().equals(markerId))return d;
        }
        return null;
    }
    private static void checkMarkerHit()throws Exception{
        Object d=drawnQaMarker();check(d!=null,"QA marker not drawn");
        int x=field(d,"x",Integer.class),y=field(d,"y",Integer.class);
        var menu=field(map,"contextMenu",V4ContextMenu.class);menu.close();
        check(map.mouseClicked(x,y,1),"marker right click not consumed");
        var target=field(menu,"target",V4ContextMenu.Target.class);
        check(target!=null&&target.marker()!=null&&target.marker().id().equals(markerId),"drawn marker hit failed");
        menu.close();
    }
    // Persisted FULL fixture in the disposable acceptance world, well away from the initial player.
    private static int unloadedX=1528,unloadedZ=10312;
    private static final int MISSING_X=2000008,MISSING_Z=2000008;
    private static double originX,originY,originZ;
    private static volatile Boolean diskPreflight,diskAfterReject,landingVerified;
    private static volatile String teleportFixtureError;
    private static void openTeleportTest(Minecraft mc,int x,int y,int z,MapTeleport.Mode mode){
        mc.setScreen(new V5TeleportScreen(map,map,session.dimension,x,y,z,mode));
    }
    private static void assertUnmoved(Minecraft mc){
        check(Math.hypot(mc.player.getX()-originX,mc.player.getZ()-originZ)<.1,"rejected teleport moved player horizontally");
    }
    private static boolean rejected(Minecraft mc,MapTeleport.Result expected)throws Exception{
        check(mc.screen instanceof V5TeleportScreen,"rejected teleport unexpectedly closed screen");
        var screen=(V5TeleportScreen)mc.screen;
        if(stageTicks==3)check(press(screen,"cartograph_v4.teleport.confirm"),"teleport confirm missing");
        MapTeleport.Result result=field(screen,"result",MapTeleport.Result.class);
        if(result==null)return false;
        check(result==expected,"expected "+expected+" got "+result+" / "+screen.status());
        check(!screen.waiting()&&screen.hasError(),"rejection did not render error");
        assertUnmoved(mc);LOG.info("V5-QA TELEPORT REJECTION PASS result={}",result);return true;
    }
    private static void preflightTeleport(Minecraft mc){
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        server.execute(()->{
            try{
                var player=server.getPlayerList().getPlayer(id);var source=player.serverLevel().getChunkSource();
                var far=new net.minecraft.world.level.ChunkPos(unloadedX>>4,unloadedZ>>4);
                var missing=new net.minecraft.world.level.ChunkPos(MISSING_X>>4,MISSING_Z>>4);
                check(source.getChunkNow(far.x,far.z)==null,"far fixture already loaded");
                check(source.getChunkNow(missing.x,missing.z)==null,"missing fixture already loaded");
                var a=source.chunkMap.read(far);var b=source.chunkMap.read(missing);
                java.util.concurrent.CompletableFuture.allOf(a,b).whenComplete((ignored,error)->{
                    try{
                        if(error!=null)throw new IllegalStateException(error);
                        check(a.join().isPresent()&&"minecraft:full".equals(a.join().get().getString("Status")),"far fixture is not saved FULL");
                        check(b.join().isEmpty(),"missing fixture has disk data");
                        diskPreflight=true;
                    }catch(Throwable ex){teleportFixtureError=ex.toString();diskPreflight=false;}
                });
            }catch(Throwable ex){teleportFixtureError=ex.toString();diskPreflight=false;}
        });
    }
    private static void verifyMissingAfterReject(Minecraft mc){
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        server.execute(()->{
            try{
                var source=server.getPlayerList().getPlayer(id).serverLevel().getChunkSource();
                var pos=new net.minecraft.world.level.ChunkPos(MISSING_X>>4,MISSING_Z>>4);
                check(source.getChunkNow(pos.x,pos.z)==null,"rejected target became loaded");
                source.chunkMap.read(pos).whenComplete((saved,error)->{
                    try{check(error==null&&saved.isEmpty(),"rejected target gained disk data");diskAfterReject=true;}
                    catch(Throwable ex){teleportFixtureError=ex.toString();diskAfterReject=false;}
                });
            }catch(Throwable ex){teleportFixtureError=ex.toString();diskAfterReject=false;}
        });
    }
    private static void verifyLanding(Minecraft mc){
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
        server.execute(()->{
            try{
                var p=server.getPlayerList().getPlayer(id);var level=p.serverLevel();
                check(Math.abs(p.getX()-unloadedX-.5)<.1&&Math.abs(p.getZ()-unloadedZ-.5)<.1,"server did not arrive at far fixture");
                var feet=p.blockPosition();var below=feet.below();var head=feet.above();
                check(level.getBlockState(below).isFaceSturdy(level,below,net.minecraft.core.Direction.UP),"landing lacks support");
                check(level.getFluidState(feet).isEmpty()&&level.getFluidState(head).isEmpty()&&level.getFluidState(below).isEmpty(),"landing in fluid");
                check(level.noCollision(p,p.getBoundingBox()),"landing collides");
                check(!level.getBlockState(below).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK),"landing on magma");
                LOG.info("V5-QA TELEPORT SERVER LANDING PASS pos={} y={} moved={}",feet,p.getY(),Math.hypot(p.getX()-originX,p.getZ()-originZ));
                landingVerified=true;
            }catch(Throwable ex){teleportFixtureError=ex.toString();landingVerified=false;}
        });
    }
    private static final String TAG="V5QA-"+Long.toString(System.currentTimeMillis(),36);
    private static String categoryId;
    private static UUID markerId,regionId;
    private static long receipt;
    // A failed prior QA run can leave an authored marker at the old fixture.
    // Do not delete any existing annotations or disable real label avoidance.
    private static int[] freeMarkerPosition(Minecraft mc){
        int x=mc.player.getBlockX()+32,y=mc.player.getBlockY(),z=mc.player.getBlockZ()+16;
        for(int i=0;i<64;i++){
            final int xx=x+(i%8)*32,zz=z+(i/8)*32;
            if(session.markers.snapshot.active().stream().noneMatch(m->Math.hypot(m.x()-xx,m.z()-zz)<24))
                return new int[]{xx,y,zz};
        }
        throw new AssertionError("No separated QA marker fixture available");
    }

    private static MarkerStore.Marker marker(){return session.markers.snapshot.active().stream().filter(m->m.id().equals(markerId)).findFirst().orElseThrow();}
    private static NamedRegion region(){return session.regions.snapshot.active().stream().filter(r->r.id().equals(regionId)).findFirst().orElseThrow();}
    private static void editText(Object screen,String name,String value)throws Exception{field(screen,name,net.minecraft.client.gui.components.EditBox.class).setValue(value);}
    private static void buttonPrefix(Screen screen,String prefix){for(var child:screen.children())if(child instanceof Button b&&b.active&&b.visible&&b.getMessage().getString().startsWith(prefix)){b.onPress();return;}throw new AssertionError("button missing: "+prefix);}
    private static String tr(String key){return Component.translatable(key).getString();}
    private static void categoryManager(Minecraft mc){mc.setScreen(new V4MarkerManager(map,session));check(press(mc.screen,"cartograph_v4.categories.manage"),"category manager entry");}
    private static boolean markerDone(){return !session.markers.busy()&&session.markers.completed!=receipt;}
    private static boolean regionDone(){return !session.regions.busy()&&session.regions.completed!=receipt;}

    private V5AcceptanceQa(){}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    @SuppressWarnings("unchecked")
    private static <T>T field(Object target,String name,Class<T> type)throws Exception{
        Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return (T)f.get(target);
    }
    private static AbstractWidget widget(Screen screen,String key){
        String label=Component.translatable(key).getString();
        for(var child:screen.children())if(child instanceof AbstractWidget w&&w.getMessage().getString().equals(label)&&w.visible)return w;
        return null;
    }
    private static boolean press(Screen screen,String key){
        var w=widget(screen,key);if(!(w instanceof Button b)||!w.active)return false;b.onPress();return true;
    }
    private static void shot(Minecraft mc,String name)throws Exception{
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(mc.gameDirectory.toPath().resolve(name+".png"));}
    }
    private static void restoreHand(Minecraft mc){
        if(originalHand==null||mc.getSingleplayerServer()==null||mc.player==null)return;
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();var stack=originalHand.copy();
        server.execute(()->{ServerPlayer p=server.getPlayerList().getPlayer(id);if(p!=null){p.setItemInHand(InteractionHand.MAIN_HAND,stack);p.containerMenu.broadcastChanges();}});
        originalHand=null;
    }
    private static void fail(Minecraft mc,String message,Throwable error){
        LOG.error("V5-QA FAIL stage={} {}",stage,message,error);
        stage=99;restoreHand(mc);
        try{mc.stop();}catch(Throwable ignored){}
    }
    private static void begin(int next,String message){stage=next;stageTicks=0;stable=0;LOG.info("V5-QA stage={} {}",next,message);}
    private static V4MapSession session(V4MapScreen screen)throws Exception{return field(screen,"session",V4MapSession.class);}
    private static MapQualityBenchmark benchmark(V5QualityScreen screen)throws Exception{return field(screen,"benchmark",MapQualityBenchmark.class);}
    private static void openMap(){KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));}
    private static void createBook(Minecraft mc){
        var server=mc.getSingleplayerServer();var player=mc.player;var id=player.getUUID();
        server.execute(()->{
            try{
                ServerPlayer p=server.getPlayerList().getPlayer(id);if(p==null)throw new IllegalStateException("QA player unavailable");
                originalHand=p.getItemInHand(InteractionHand.MAIN_HAND).copy();
                ItemStack book=MapBookRegistry.MAP_BOOK.get().getDefaultInstance();
                String dimension=p.level().dimension().location().toString();
                check(MapBookData.bind(book,p.getBlockX(),p.getBlockZ(),dimension),"book bind");
                check(MapBookData.addPage(book)&&MapBookData.addPage(book),"book page upgrades");
                CustomData.update(DataComponents.CUSTOM_DATA,book,t->{t.putInt("cartograph_v4_ink_tenths",100);t.putInt("cartograph_v4_pigment_tenths",50);t.putInt("cartograph_v4_glow_tenths",10);});
                MapBookData.reveal(book,0,0xffL);MapBookData.reveal(book,2,0x0fL);
                p.setItemInHand(InteractionHand.MAIN_HAND,book);p.containerMenu.broadcastChanges();bookReady=true;
            }catch(Throwable ex){LOG.error("V5-QA book fixture failed",ex);bookReady=false;}
        });
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("cartograph.v5.qa")||stage==99)return;
        Minecraft mc=Minecraft.getInstance();
        try{
            long now=System.nanoTime();if(started==0)started=now;
            if(now-started>TIMEOUT)throw new AssertionError("overall timeout");
            if(mc.player==null||mc.getSingleplayerServer()==null)return;
            stageTicks++;
            if(stage>=15&&stage<99&&stageTicks>(stage>=70?600:240))throw new AssertionError("acceptance stage timeout");
            if(stage==-1){
                check(mc.gameDirectory.getName().contains("cartograph-v5-ui-qa"),"not isolated V5 QA game directory");
                mc.options.pauseOnLostFocus=false;
                LOG.info("V5-QA START world={} renderer={} vendor={} version={} window={}x{}",
                    mc.getSingleplayerServer().getWorldData().getLevelName(),
                    org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER),
                    org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VENDOR),
                    org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION),
                    mc.getWindow().getWidth(),mc.getWindow().getHeight());
                begin(0,"wait for world initialization");return;
            }
            switch(stage){
                case 0->{if(mc.screen==null&&stageTicks>=60){openMap();begin(1,"open native map");}}
                case 1->{
                    if(mc.screen instanceof V4MapScreen current){
                        map=current;session=session(current);
                        if(session.exactPages()+session.fallbackPages()>0&&session.drawCalls()>0)stable++;else stable=0;
                        if(stageTicks%100==0)LOG.info("V5-QA map warmup exact={} fallback={} drawCalls={} queued={}",session.exactPages(),session.fallbackPages(),session.drawCalls(),session.io.queued());
                        if(stable>=20){
                            shot(mc,"v5-map-main");
                            session.display.quality(MapRenderQuality.defaults().select(MapRenderQuality.Preset.SMOOTH));
                            mc.setScreen(new V4MarkerEditor(map,session,null,mc.player.getBlockX(),mc.player.getBlockY(),mc.player.getBlockZ(),false));
                            begin(77,"open color picker from real marker editor");
                        }
                    }else if(stageTicks>1200)throw new AssertionError("map screen did not open");
                }
                case 77->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        String color=Component.translatable("cartograph_v4.editor.color","#FFCC55").getString();
                        for(var child:editor.children())if(child instanceof Button b&&b.visible&&b.getMessage().getString().equals(color)){b.onPress();break;}
                        check(mc.screen instanceof V5ColorPicker,"marker color button not found");
                        begin(78,"custom HSV and RGB/HEX color interaction");
                    }
                }
                case 78->{
                    if(stageTicks>=5&&mc.screen instanceof V5ColorPicker picker){
                        checkWidgetBounds(picker);
                        var hex=field(picker,"hex",net.minecraft.client.gui.components.EditBox.class);
                        var rgb=field(picker,"rgb",net.minecraft.client.gui.components.EditBox[].class);
                        var confirm=field(picker,"confirm",Button.class);
                        hex.setValue("#XYZ123");check(!confirm.active,"invalid HEX enabled confirm");
                        hex.setValue("#123456");
                        check(confirm.active&&rgb[0].getValue().equals("18")&&rgb[1].getValue().equals("52")&&rgb[2].getValue().equals("86"),"HEX to RGB");
                        rgb[1].setValue("200");check(hex.getValue().equals("#12C856"),"RGB to HEX");
                        rgb[0].setValue("256");check(!confirm.active,"invalid RGB enabled confirm");
                        var hue=field(picker,"hueBar",MapHudLayout.Rect.class);
                        var sv=field(picker,"sv",MapHudLayout.Rect.class);
                        picker.clickUi(hue.x()+2,hue.y()+(hue.h()-1)*.33,0);picker.releaseUi(hue.x()+2,hue.y()+(hue.h()-1)*.33,0);
                        picker.clickUi(sv.x()+sv.w()*.5,sv.y()+sv.h()*.4,0);
                        picker.dragUi(sv.x()+sv.w()+10,sv.y()-10,0,20,-20);picker.releaseUi(sv.x()+sv.w()+10,sv.y()-10,0);
                        check(confirm.active&&Integer.parseInt(rgb[1].getValue())>=250,"HSV drag did not update preview/fields");
                        hex.setValue("#34AB76");begin(79,"capture modal and apply custom color");
                    }
                }
                case 79->{
                    if(stageTicks>=5&&mc.screen instanceof V5ColorPicker picker){
                        shot(mc,"v5-rc2-color-picker");
                        check(press(picker,"cartograph_v4.color.apply"),"color apply unavailable");
                        check(mc.screen instanceof V4MarkerEditor,"color apply did not return parent");
                        check(field(mc.screen,"color",Integer.class)==0x34ab76,"color not applied to marker draft");
                        LOG.info("V5-QA CUSTOM COLOR PASS HEX/RGB, invalid inputs, HSV drag and apply");
                        mc.setScreen(map);begin(2,"map visible and terrain pages stable");
                    }
                }
                case 2->{
                    if(session.resolution.applied()&&!session.resolution.status().contains("native fallback")){
                        LOG.info("V5-QA RESOLUTION PASS {}",session.resolution.status());
                        map.keyPressed(GLFW.GLFW_KEY_O,0,0);
                        Object panel=field(map,"displayPanel",V4DisplayPanel.class);
                        Method layout=V4DisplayPanel.class.getDeclaredMethod("layout",int.class,int.class);layout.setAccessible(true);
                        MapHudLayout.Rect r=(MapHudLayout.Rect)layout.invoke(panel,map.width,map.height);
                        ((V4DisplayPanel)panel).click(r.x()+r.w()/2.0,r.y()+22+8*24+12,0,map.width,map.height);
                        check(mc.screen instanceof V5QualityScreen,"display panel quality entry");
                        begin(3,"quality editor opened from display panel");
                    }else if(stageTicks>200)throw new AssertionError("offscreen resolution target not applied: "+session.resolution.status());
                }
                case 3->{
                    if(mc.screen instanceof V5QualityScreen quality){
                        if(stageTicks==5){benchmarkOrigin=field(map,"camera",MapCamera.class);benchmarkOriginalQuality=session.display.quality();shot(mc,"v5-quality-editor");check(press(quality,"cartograph_v4.quality.benchmark"),"benchmark button missing");}
                        if(stageTicks>5){
                            MapQualityBenchmark b=benchmark(quality);check(b!=null,"benchmark not created");
                            if(b.failure()!=null)throw new AssertionError("benchmark failed: "+b.failure()+" preset="+b.preset()+" progress="+b.progress()+" completed="+b.results().size()+" exact="+session.exactPages()+" fallback="+session.fallbackPages());
                            if(!b.running()){
                                check(b.sceneCount()==3&&b.results().size()==12&&b.summaries().size()==4,"expected 3 scenes x 4 preset measurements");
                                LOG.info("V5-QA BENCHMARK PASS views={} results={} summary={}",b.sceneCount(),b.results(),b.summaries());
                                check(press(quality,"cartograph_v4.quality.benchmark_results"),"benchmark results button missing");
                                begin(4,"show measured quality results");
                            }
                        }
                    }else if(stageTicks>100)throw new AssertionError("quality editor closed unexpectedly");
                }
                case 4->{
                    if(mc.screen instanceof V5QualityResults results){
                        shot(mc,"v5-quality-results");
                        check(press(results,"cartograph_v4.quality.benchmark_choose"),"recommendation action unavailable");
                        begin(5,"accept recommendation into editor draft");
                    }else if(stageTicks>100)throw new AssertionError("quality result screen did not open");
                }
                case 5->{
                    if(mc.screen instanceof V5QualityScreen quality){
                        check(press(quality,"cartograph_v4.editor.cancel"),"quality cancel button missing");
                        begin(6,"discard QA draft and return to map");
                    }else if(stageTicks>100)throw new AssertionError("quality editor did not return");
                }
                case 6->{
                    if(mc.screen==map){
                        check(benchmarkOrigin.equals(field(map,"camera",MapCamera.class))&&benchmarkOrigin.equals(session.camera),"benchmark did not restore original view");
                        check(benchmarkOriginalQuality.equals(session.display.quality()),"discarded benchmark draft changed preferences");
                        LOG.info("V5-QA BENCHMARK RESTORE PASS camera and quality");

                        MapCamera before=field(map,"camera",MapCamera.class);
                        double x=map.width*.52,y=map.height*.52;
                        map.mouseClicked(x,y,0);map.mouseDragged(x+34,y+18,0,34,18);map.mouseReleased(x+34,y+18,0);
                        MapCamera panned=field(map,"camera",MapCamera.class);
                        check(!before.equals(panned),"left drag did not pan map");
                        map.mouseScrolled(x,y,0,1);
                        MapCamera zoomed=field(map,"camera",MapCamera.class);
                        check(zoomed.pixelsPerBlock()!=panned.pixelsPerBlock(),"wheel zoom did not change map scale");
                        LOG.info("V5-QA INPUT PASS pan={} zoom={}",panned,zoomed);
                        session.display.cameraAnimations(false);
                        map.keyPressed(GLFW.GLFW_KEY_N,0,0);
                        session.display.cameraAnimations(true);
                        session.display.annotationAnimations(true);
                        session.display.annotationMode(MapAnnotationMotion.Mode.AUTO);
                        MapCamera flat=field(map,"camera",MapCamera.class);
                        check(flat.elevationDegrees()==90,"flat camera reset");
                        // Inject modifier at screen dispatch, not at the OS/GLFW keyboard layer.
                        map.mouseClicked(x,y,0,true);
                        map.mouseDragged(x+40,y+80,0,40,80);
                        MapCamera tilted=field(map,"camera",MapCamera.class);
                        check(tilted.elevationDegrees()<90&&tilted.yawDegrees()!=flat.yawDegrees(),"Ctrl-left orbit did not change both angles");
                        map.mouseReleased(x+40,y+80,0);
                        map.mouseDragged(x+50,y+90,0,10,10);
                        check(tilted.equals(field(map,"camera",MapCamera.class)),"orbit persisted after release");
                        map.mouseClicked(x,y,2,true);map.mouseDragged(x+20,y+20,2,20,20);map.mouseReleased(x+20,y+20,2);
                        check(tilted.equals(field(map,"camera",MapCamera.class)),"middle button moved camera");
                        map.mouseClicked(x,y,0,true);
                        check(field(map,"orbit",MapOrbitGesture.class).active(),"orbit capture missing");
                        boolean focused=mc.isWindowActive();
                        try{mc.setWindowActive(false);map.tick();}finally{mc.setWindowActive(focused);}
                        check(!field(map,"orbit",MapOrbitGesture.class).active(),"orbit persisted after focus loss");
                        map.mouseDragged(x+20,y+20,0,20,20);
                        check(tilted.equals(field(map,"camera",MapCamera.class)),"stale drag moved camera after focus loss");
                        LOG.info("V5-QA ORBIT PASS screen-dispatch yaw={} elevation={} release/middle/focus-reset",tilted.yawDegrees(),tilted.elevationDegrees());
                        begin(60,"wait for tilted map and annotation motion");
                    }
                }
                case 60->{
                    if(stageTicks>=15&&mc.screen==map){
                        check(field(map,"annotationLift",Double.class)>.5,"automatic 2.5D annotation lift missing");
                        shot(mc,"v5-map-tilted");
                        map.keyPressed(GLFW.GLFW_KEY_N,0,0);
                        check(field(map,"cameraTransition",MapCameraTransition.class).active(),"camera transition did not start");
                        begin(61,"return to flat map with animation");
                    }
                }
                case 61->{
                    if(stageTicks>=20&&mc.screen==map){
                        check(field(map,"camera",MapCamera.class).elevationDegrees()==90,"flat animation did not reach target");
                        check(!field(map,"cameraTransition",MapCameraTransition.class).active(),"camera transition did not finish");
                        check(field(map,"annotationLift",Double.class)<.01,"annotation did not return to flat");
                        LOG.info("V5-QA CAMERA TRANSITION PASS");
                        var player=mc.player;targetX=player.getBlockX();targetZ=player.getBlockZ();teleportY=player.getBlockY();
                        mc.setScreen(new V5TeleportScreen(map,map,session.dimension,targetX,teleportY,targetZ,MapTeleport.Mode.SURFACE));
                        begin(7,"open explicit teleport confirmation");
                    }
                }
                case 7->{
                    if(mc.screen instanceof V5TeleportScreen teleport){
                        if(stageTicks==3)check(press(teleport,"cartograph_v4.teleport.confirm"),"teleport confirm button missing");
                        if(stageTicks>200)throw new AssertionError("teleport response: "+teleport.status());
                    }else if(mc.screen==null&&stageTicks>3){
                        check(Math.abs(mc.player.getX()-targetX)<1.5&&Math.abs(mc.player.getZ()-targetZ)<1.5,"teleport did not land at requested horizontal position");
                        LOG.info("V5-QA TELEPORT PASS target={},{} y={}",targetX,targetZ,mc.player.getY());
                        begin(8,"reopen map after teleport");openMap();
                    }
                }
                case 8->{
                    if(mc.screen instanceof V4MapScreen current){map=current;session=session(current);mc.setScreen(null);createBook(mc);begin(9,"create disposable three-page atlas after closing world map");}
                    else if(stageTicks>100)throw new AssertionError("map did not reopen after teleport");
                }
                case 9->{
                    if(bookReady&&mc.screen==null&&mc.player.getMainHandItem().is(MapBookRegistry.MAP_BOOK.get())&&!bookUseRequested){
                        mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);bookUseRequested=true;
                    }
                    if(mc.screen instanceof V4MapBookScreen reader&&stageTicks>=20){
                        check(field(reader,"count",Integer.class)==3,"book page count");
                        check(field(reader,"page",Integer.class)==0,"initial atlas page");
                        shot(mc,"v5-book-reader");
                        check(reader.keyPressed(GLFW.GLFW_KEY_I,0,0),"atlas index shortcut");
                        begin(10,"open geographic atlas index");
                    }else if(stageTicks>160)throw new AssertionError("atlas reader did not open");
                }
                case 10->{
                    if(mc.screen instanceof V5BookIndexScreen index){
                        List<MapBookIndexLayout.Cell> cells=field(index,"cells",List.class);
                        check(cells.size()==25,"index should display all 25 page positions");
                        check(cells.stream().filter(MapBookIndexLayout.Cell::unlocked).count()==3,"index unlocked-page count");
                        AbstractWidget third=widget(index,"3"),fourth=widget(index,"4");
                        check(third!=null&&third.active,"third page should be selectable");
                        check(fourth!=null&&!fourth.active,"locked fourth page must be disabled");
                        shot(mc,"v5-book-index");((Button)third).onPress();begin(11,"direct jump to unlocked third page");
                    }else if(stageTicks>100)throw new AssertionError("atlas index screen did not open");
                }
                case 11->{
                    if(mc.screen instanceof V4MapBookScreen reader){
                        check(field(reader,"page",Integer.class)==2,"direct index page jump");
                        mc.setScreen(null);restoreHand(mc);begin(12,"close atlas and restore QA inventory");openMap();
                    }else if(stageTicks>100)throw new AssertionError("index did not return to reader");
                }
                case 12->{
                    if(mc.screen instanceof V4MapScreen current){
                        map=current;map.keyPressed(GLFW.GLFW_KEY_B,0,0);
                        check(mc.screen instanceof V4MarkerManager,"marker manager entry");begin(13,"render marker manager");
                    }else if(stageTicks>120)throw new AssertionError("map did not return for manager checks");
                }
                case 13->{
                    check(mc.screen instanceof V4MarkerManager,"marker manager closed unexpectedly");
                    if(stageTicks>=6){
                        shot(mc,"v5-marker-manager");mc.setScreen(map);map.keyPressed(GLFW.GLFW_KEY_G,0,0);
                        check(mc.screen instanceof V4RegionManager,"region manager entry");begin(14,"render region manager");
                    }
                }
                case 14->{
                    check(mc.screen instanceof V4RegionManager,"region manager closed unexpectedly");
                    if(stageTicks>=6&&stageTicks%3==0){
                        shot(mc,"v5-region-manager-"+V4UiTheme.current().name().toLowerCase(Locale.ROOT));
                        var manager=(V4RegionManager)mc.screen;
                        var search=field(manager,"search",net.minecraft.client.gui.components.EditBox.class);
                        check(search instanceof V5TextField,"region search uses vanilla chrome");
                        check(manager.clickUi(search.getX()-2,search.getY()-2,0)&&search.isFocused(),"themed field edge click did not focus");
                        check(V4UiTheme.cycle(),"theme cycle failed");
                        if(stageTicks<12)return;
                        LOG.info("V5-QA MANAGERS PASS marker and region managers");
                        originalGuiScale=mc.options.guiScale().get();originalMapUi=session.display.ui();
                        mc.options.guiScale().set(4);session.display.ui(20);mc.resizeDisplay();
                        begin(62,"narrow logical layout at high GUI scale");
                    }
                }
                case 62->{
                    if(stageTicks>=8&&mc.screen instanceof V4RegionManager manager){
                        checkWidgetBounds(manager);
                        LOG.info("V5-QA NARROW REGION PASS logical={}x{} scale={}",manager.ui.width(),manager.ui.height(),manager.ui.scale());
                        shot(mc,"v5-region-manager-narrow");
                        mc.setScreen(new V4MarkerManager(map,session));begin(63,"narrow marker manager");
                    }
                }
                case 63->{
                    if(stageTicks>=8&&mc.screen instanceof V4MarkerManager manager){
                        checkWidgetBounds(manager);shot(mc,"v5-marker-manager-narrow");
                        LOG.info("V5-QA NARROW MARKER PASS logical={}x{}",manager.ui.width(),manager.ui.height());
                        mc.options.guiScale().set(originalGuiScale);session.display.ui(originalMapUi);mc.resizeDisplay();
                        categoryManager(mc);begin(15,"create custom category");
                    }
                }
                case 15->{
                    if(stageTicks>=5&&!session.markers.busy()&&mc.screen instanceof V5MarkerCategoryManager manager){
                        editText(manager,"name",TAG);receipt=session.markers.completed;
                        check(press(manager,"cartograph_v4.categories.add"),"category add");begin(16,"await category persistence");
                    }
                }
                case 16->{
                    if(markerDone()&&stageTicks>=6){
                        check(session.markers.success,"category save failed");
                        categoryId=session.markers.snapshot.categories().stream().filter(c->c.name().equals(TAG)).findFirst().orElseThrow().id();
                        shot(mc,"v5-category-manager");var pos=freeMarkerPosition(mc);mc.setScreen(new V4MarkerEditor(map,session,null,pos[0],pos[1],pos[2],false));
                        begin(17,"create marker through editor");
                    }
                }
                case 17->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        editText(editor,"name",TAG);editText(editor,"description","QA marker");
                        markerId=field(editor,"id",UUID.class);
                        buttonPrefix(editor,Component.translatable("cartograph_v4.editor.icon","").getString().strip());begin(18,"search marker icon");
                    }
                }
                case 18->{
                    if(stageTicks>=5&&mc.screen instanceof V5MarkerIconPicker picker){
                        editText(picker,"search",tr("cartograph_v4.editor.icon.train"));
                        var matches=field(picker,"matches",List.class);check(matches.contains(MarkerStore.Icon.TRAIN),"train search");
                        var buttons=field(picker,"cells",List.class);((Button)buttons.get(matches.indexOf(MarkerStore.Icon.TRAIN))).onPress();
                        shot(mc,"v5-marker-icons");check(press(picker,"cartograph_v4.icons.choose"),"icon confirm");begin(19,"choose marker category");
                    }
                }
                case 19->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        buttonPrefix(editor,Component.translatable("cartograph_v4.editor.category","").getString().strip());begin(20,"search custom category");
                    }
                }
                case 20->{
                    if(stageTicks>=5&&mc.screen instanceof V5CategoryPicker picker){
                        for(var c:picker.children())if(c instanceof net.minecraft.client.gui.components.EditBox box){box.setValue(TAG);break;}
                        buttonPrefix(picker,TAG);begin(21,"save categorized marker");
                    }
                }
                case 21->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        shot(mc,"v5-marker-editor");receipt=session.markers.completed;
                        check(press(editor,"cartograph_v4.editor.save"),"save marker");begin(22,"await marker save");
                    }
                }
                case 22->{
                    if(markerDone()&&mc.screen==map){
                        check(session.markers.success&&marker().icon()==MarkerStore.Icon.TRAIN&&marker().categoryId().equals(categoryId),"marker icon/category persistence");
                        var m=marker();chooseCamera(map,new MapCamera(m.x(),m.y(),m.z(),2,0,90));
                        check(session.layers.markerVisible(m),"QA marker hidden by category/layer filter");
                        begin(64,"flat marker rendering and hit");
                    }
                }
                case 64->{
                    if(stageTicks==120&&drawnQaMarker()==null)LOG.warn("V5-QA marker wait: active={} drawn={} visible={} camera={}",session.markers.snapshot.active().size(),field(map,"drawnMarkers",List.class).size(),session.layers.markerVisible(marker()),field(map,"camera",MapCamera.class));
                    if(stageTicks>=12&&mc.screen==map&&drawnQaMarker()!=null){
                        checkMarkerHit();shot(mc,"v5-marker-flat");check(field(map,"annotationLift",Double.class)<.01,"flat marker lift");
                        session.style=MapRaster.Style.HAND_ANCIENT;begin(80,"hand marker appearance");
                    }
                }
                case 80->{
                    if(stageTicks>=15&&mc.screen==map&&drawnQaMarker()!=null){
                        checkMarkerHit();shot(mc,"v5-rc2-marker-hand");session.style=MapRaster.Style.SATELLITE_MODERN;
                        var m=marker();chooseCamera(map,new MapCamera(m.x(),m.y(),m.z(),2,0,45));
                        begin(65,"raised marker rendering and hit");
                    }
                }
                case 65->{
                    if(stageTicks>=20&&mc.screen==map&&drawnQaMarker()!=null){
                        check(field(map,"annotationLift",Double.class)>.9,"raised marker lift");
                        checkMarkerHit();shot(mc,"v5-marker-raised");
                        LOG.info("V5-QA MARKER HIT PASS flat and raised native context target");
                        var m=marker();chooseCamera(map,new MapCamera(m.x(),m.y(),m.z(),2,0,90));
                        categoryManager(mc);begin(23,"rename category");
                    }
                }
                case 23->{
                    if(stageTicks>=5&&mc.screen instanceof V5MarkerCategoryManager manager){
                        buttonPrefix(manager,TAG);editText(manager,"name",TAG+"-R");receipt=session.markers.completed;
                        check(press(manager,"cartograph_v4.categories.rename_save"),"rename category");begin(24,"await renamed category");
                    }
                }
                case 24->{
                    if(markerDone()&&stageTicks>=5&&mc.screen instanceof V5MarkerCategoryManager manager){
                        check(session.markers.success&&session.markers.snapshot.category(categoryId).name().equals(TAG+"-R")&&marker().categoryId().equals(categoryId),"category rename stable ID");
                        // Select the row-specific delete button, not another category's button.
                        var row=widget(manager,TAG+"-R");check(row!=null,"renamed row");
                        for(var c:manager.children())if(c instanceof Button b&&b.getY()==row.getY()&&b.getMessage().getString().equals(tr("cartograph_v4.manager.purge"))){b.onPress();break;}
                        receipt=session.markers.completed;check(press(manager,"cartograph_v4.manager.confirm"),"confirm category migration");begin(25,"await category deletion/migration");
                    }
                }
                case 25->{
                    if(markerDone()){
                        check(session.markers.success&&session.markers.snapshot.category(categoryId)==null&&marker().categoryId().equals(MarkerStore.builtinId(MarkerStore.Category.GENERAL)),"category migration");
                        var m=marker();mc.setScreen(new V4MarkerEditor(map,session,m,m.x(),m.y(),m.z(),false));begin(26,"edit marker");
                    }
                }
                case 26->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        editText(editor,"name",TAG+"-edited");receipt=session.markers.completed;check(press(editor,"cartograph_v4.editor.save"),"edit marker save");begin(27,"await marker edit");
                    }
                }
                case 27->{
                    if(markerDone()&&mc.screen==map){
                        check(session.markers.success&&marker().name().equals(TAG+"-edited"),"marker edit persisted");
                        var m=marker();mc.setScreen(new V4MarkerEditor(map,session,m,m.x(),m.y(),m.z(),false));begin(28,"delete marker");
                    }
                }
                case 28->{
                    if(stageTicks>=5&&mc.screen instanceof V4MarkerEditor editor){
                        check(press(editor,"cartograph_v4.editor.delete"),"delete marker");receipt=session.markers.completed;check(press(editor,"cartograph_v4.editor.confirm"),"confirm marker delete");begin(29,"await marker trash");
                    }
                }
                case 29->{
                    if(markerDone()&&mc.screen==map){
                        check(session.markers.success&&session.markers.snapshot.trash().stream().anyMatch(m->m.id().equals(markerId)),"marker trash");
                        receipt=session.markers.completed;check(session.markers.change(new MarkerStore.Change(MarkerStore.Action.RESTORE,markerId,null)),"restore marker");begin(30,"restore marker through client state");
                    }
                }
                case 30->{
                    if(markerDone()){
                        check(session.markers.success&&marker().name().equals(TAG+"-edited"),"restore persisted");
                        receipt=session.markers.completed;check(session.markers.change(new MarkerStore.Change(MarkerStore.Action.DELETE,markerId,null)),"cleanup marker");begin(31,"cleanup marker");
                    }
                }
                case 31->{
                    if(markerDone()){
                        receipt=session.markers.completed;check(session.markers.change(new MarkerStore.Change(MarkerStore.Action.PURGE,markerId,null)),"purge marker");begin(32,"await marker cleanup");
                    }
                }
                case 32->{
                    if(markerDone()&&!session.regions.busy()&&session.regions.snapshot!=null){
                        check(session.markers.success&&session.markers.snapshot.trash().stream().noneMatch(m->m.id().equals(markerId)),"marker purged");
                        LOG.info("V5-QA ANNOTATION PASS category create/rename/delete migration; icon search; marker create/edit/trash/restore/purge");
                        map.beginRegion();begin(33,"draw polygon using map right clicks");
                    }
                }
                case 33->{
                    if(stageTicks==5){
                        double x=map.width*.5,y=map.height*.5;
                        for(int[] p:new int[][]{{-40,-40},{40,-40},{40,40},{-40,40}})map.mouseClicked(x+p[0],y+p[1],1);
                    }
                    if(stageTicks==9){shot(mc,"v5-region-draft");map.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);check(mc.screen instanceof V4RegionEditor,"finish polygon");begin(34,"name and save polygon");
                    }
                }
                case 34->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionEditor editor){
                        editText(editor,"name",TAG);editText(editor,"description","QA polygon");regionId=field(editor,"id",UUID.class);
                        shot(mc,"v5-region-editor");receipt=session.regions.completed;check(press(editor,"cartograph_v4.editor.save"),"region save");begin(35,"await polygon save");
                    }
                }
                case 35->{
                    if(regionDone()&&mc.screen==map){
                        check(session.regions.success&&region().polygon()!=null&&region().polygon().points().size()==4,"polygon persisted");
                        for(var layer:List.of(MapLayers.Layer.REGION_BORDERS,MapLayers.Layer.REGIONS))if(!session.layers.visible(layer))session.layers.toggle(layer);session.style=MapRaster.Style.SATELLITE_MODERN;map.centerRegion(region());begin(81,"flat satellite region");
                    }
                }
                case 81->{
                    if(stageTicks>=20&&mc.screen==map){
                        shot(mc,"v5-rc2-region-satellite");session.style=MapRaster.Style.HAND_ANCIENT;begin(82,"flat hand region");
                    }
                }
                case 82->{
                    if(stageTicks>=20&&mc.screen==map){
                        shot(mc,"v5-rc2-region-hand");var c=field(map,"camera",MapCamera.class);
                        chooseCamera(map,c.withAngles(0,45));begin(83,"raised hand region");
                    }
                }
                case 83->{
                    if(stageTicks>=25&&mc.screen==map){
                        shot(mc,"v5-rc2-region-raised");LOG.info("V5-QA REGION STYLE {}",session.regionBorderStatus());
                        session.style=MapRaster.Style.SATELLITE_MODERN;map.centerRegion(region());
                        var r=region();mc.setScreen(new V4RegionEditor(map,session.regions,r,r.minX(),r.minZ(),r.maxX(),r.maxZ()));begin(36,"edit polygon vertices");
                    }
                }
                case 36->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionEditor editor){
                        check(press(editor,"cartograph_v4.editor.edit_vertices"),"edit vertices");begin(37,"drag vertex");
                    }
                }
                case 37->{
                    if(stageTicks>=5&&mc.screen==map){
                        var draft=field(map,"regionDraft",RegionDraft.class);var c=field(map,"camera",MapCamera.class);var v=draft.points().getFirst();var pt=c.project(new MapCamera.World(v.x(),c.y(),v.z()));double x=map.width/2.+pt.x(),y=map.height/2.+pt.y();
                        map.mouseClicked(x,y,0);map.mouseDragged(x-12,y-10,0,-12,-10);map.mouseReleased(x-12,y-10,0);
                        check(!draft.points().getFirst().equals(v),"vertex moved");map.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);check(mc.screen instanceof V4RegionEditor,"vertex finish");begin(38,"save changed polygon");
                    }
                }
                case 38->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionEditor editor){
                        receipt=session.regions.completed;check(press(editor,"cartograph_v4.editor.save"),"save edited polygon");begin(39,"await edited polygon");
                    }
                }
                case 39->{
                    if(regionDone()&&mc.screen==map){
                        check(session.regions.success,"edited polygon persisted");map.keyPressed(GLFW.GLFW_KEY_G,0,0);begin(40,"region search");
                    }
                }
                case 40->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionManager manager){
                        editText(manager,"search",TAG);begin(41,"await filtered region list");
                    }
                }
                case 41->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionManager manager){
                        check(widget(manager,TAG)!=null,"search found polygon");shot(mc,"v5-region-search");buttonPrefix(manager,TAG);begin(42,"delete polygon");
                    }
                }
                case 42->{
                    if(stageTicks>=5&&mc.screen instanceof V4RegionEditor editor){
                        check(press(editor,"cartograph_v4.editor.delete"),"delete region");receipt=session.regions.completed;check(press(editor,"cartograph_v4.editor.confirm"),"confirm region delete");begin(43,"await region trash");
                    }
                }
                case 43->{
                    if(regionDone()&&mc.screen==map){
                        check(session.regions.success&&session.regions.snapshot.trash().stream().anyMatch(r->r.id().equals(regionId)),"region trash");
                        receipt=session.regions.completed;check(session.regions.change(new NamedRegionStore.Change(MarkerStore.Action.RESTORE,regionId,null)),"restore region");begin(44,"restore region through client state");
                    }
                }
                case 44->{
                    if(regionDone()){
                        check(session.regions.success&&region().polygon()!=null,"region restored");
                        receipt=session.regions.completed;check(session.regions.change(new NamedRegionStore.Change(MarkerStore.Action.DELETE,regionId,null)),"cleanup region");begin(45,"cleanup region");
                    }
                }
                case 45->{
                    if(regionDone()){
                        receipt=session.regions.completed;check(session.regions.change(new NamedRegionStore.Change(MarkerStore.Action.PURGE,regionId,null)),"purge region");begin(46,"await region cleanup");
                    }
                }
                case 46->{
                    if(regionDone()){
                        check(session.regions.success&&session.regions.snapshot.trash().stream().noneMatch(r->r.id().equals(regionId)),"region purged");
                        LOG.info("V5-QA REGION PASS polygon draw/save/vertex edit/search/trash/restore/purge");
                        originX=mc.player.getX();originY=mc.player.getY();originZ=mc.player.getZ();
                        if(Math.hypot(unloadedX-originX,unloadedZ-originZ)<=512){unloadedX=2587;unloadedZ=10046;}
                        check(Math.hypot(unloadedX-originX,unloadedZ-originZ)>512,"far fixture too close");
                        preflightTeleport(mc);begin(70,"verify unloaded FULL and absent disk fixtures");
                    }
                }
                case 70->{
                    if(diskPreflight!=null){
                        check(diskPreflight,"teleport fixture: "+teleportFixtureError);
                        LOG.info("V5-QA TELEPORT PREFLIGHT PASS saved FULL unloaded target={},{} absent target={},{}",unloadedX,unloadedZ,MISSING_X,MISSING_Z);
                        openTeleportTest(mc,MISSING_X,0,MISSING_Z,MapTeleport.Mode.SURFACE);
                        begin(71,"reject absent target through real network request");
                    }
                }
                case 71->{
                    if(rejected(mc,MapTeleport.Result.NOT_GENERATED)){
                        shot(mc,"v5-teleport-not-generated");verifyMissingAfterReject(mc);
                        begin(72,"confirm rejected target remains absent");
                    }
                }
                case 72->{
                    if(diskAfterReject!=null){
                        check(diskAfterReject,"missing target verification: "+teleportFixtureError);
                        LOG.info("V5-QA TELEPORT ABSENT PASS no loaded chunk or disk data after rejection");
                        openTeleportTest(mc,30000000,0,0,MapTeleport.Mode.SURFACE);
                        begin(73,"reject invalid world coordinates");
                    }
                }
                case 73->{
                    if(rejected(mc,MapTeleport.Result.OUT_OF_BOUNDS)){
                        openTeleportTest(mc,mc.player.getBlockX(),mc.level.getMaxBuildHeight()-2,mc.player.getBlockZ(),MapTeleport.Mode.EXACT);
                        begin(74,"reject unsupported exact landing");
                    }
                }
                case 74->{
                    if(rejected(mc,MapTeleport.Result.UNSAFE)){
                        openTeleportTest(mc,unloadedX,0,unloadedZ,MapTeleport.Mode.SURFACE);
                        begin(75,"teleport to persisted FULL unloaded chunk");
                    }
                }
                case 75->{
                    if(mc.screen instanceof V5TeleportScreen teleport){
                        if(stageTicks==3)check(press(teleport,"cartograph_v4.teleport.confirm"),"far teleport confirm missing");
                        var result=field(teleport,"result",MapTeleport.Result.class);
                        check(result==null,"far teleport rejected: "+result+" / "+teleport.status());
                    }else if(mc.screen==null&&Math.abs(mc.player.getX()-unloadedX-.5)<.1&&Math.abs(mc.player.getZ()-unloadedZ-.5)<.1){
                        check(Math.hypot(mc.player.getX()-originX,mc.player.getZ()-originZ)>512,"far teleport did not move player");
                        verifyLanding(mc);begin(76,"verify actual server landing");
                    }
                }
                case 76->{
                    if(landingVerified!=null){
                        check(landingVerified,"landing verification: "+teleportFixtureError);
                        shot(mc,"v5-teleport-far-landing");
                        LOG.info("V5-QA TELEPORT FAR PASS saved FULL unloaded fixture, moved >512 blocks");
                        mc.setScreen(null);begin(99,"PASS");LOG.info("V5-QA PASS all stages completed");mc.stop();
                    }
                }
                default->{}
            }
        }catch(Throwable ex){fail(mc,ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage(),ex);}
    }
}
