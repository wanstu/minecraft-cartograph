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
    private static final long TIMEOUT=300_000_000_000L;
    private static long started;
    private static int stage=-1,stageTicks,stable;
    private static V4MapScreen map;
    private static V4MapSession session;
    private static volatile ItemStack originalHand;
    private static volatile boolean bookReady;
    private static int targetX,targetZ,teleportY;
    private static boolean bookUseRequested;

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
                            begin(2,"map visible and terrain pages stable");
                        }
                    }else if(stageTicks>1200)throw new AssertionError("map screen did not open");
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
                        if(stageTicks==5){shot(mc,"v5-quality-editor");check(press(quality,"cartograph_v4.quality.benchmark"),"benchmark button missing");}
                        if(stageTicks>5){
                            MapQualityBenchmark b=benchmark(quality);check(b!=null,"benchmark not created");
                            if(b.failure()!=null)throw new AssertionError("benchmark failed: "+b.failure());
                            if(!b.running()){
                                check(b.results().size()==4,"expected four preset measurements");
                                LOG.info("V5-QA BENCHMARK PASS lod={} results={}",b.lod(),b.results());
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
                        MapCamera before=field(map,"camera",MapCamera.class);
                        double x=map.width*.52,y=map.height*.52;
                        map.mouseClicked(x,y,0);map.mouseDragged(x+34,y+18,0,34,18);map.mouseReleased(x+34,y+18,0);
                        MapCamera panned=field(map,"camera",MapCamera.class);
                        check(!before.equals(panned),"left drag did not pan map");
                        map.mouseScrolled(x,y,0,1);
                        MapCamera zoomed=field(map,"camera",MapCamera.class);
                        check(zoomed.pixelsPerBlock()!=panned.pixelsPerBlock(),"wheel zoom did not change map scale");
                        LOG.info("V5-QA INPUT PASS pan={} zoom={}",panned,zoomed);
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
                    if(stageTicks>=6){
                        shot(mc,"v5-region-manager");
                        LOG.info("V5-QA MANAGERS PASS marker and region managers");
                        mc.setScreen(null);begin(99,"PASS");
                        LOG.info("V5-QA PASS all stages completed; screenshots saved in {}",mc.gameDirectory);mc.stop();
                    }
                }
                default->{}
            }
        }catch(Throwable ex){fail(mc,ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage(),ex);}
    }
}
