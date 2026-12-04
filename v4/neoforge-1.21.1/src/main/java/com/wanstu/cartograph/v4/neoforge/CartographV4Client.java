package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Integrated-server development map. Multiplayer transport remains separate. */
@Mod(value="cartograph_v4_dev",dist=Dist.CLIENT)
public final class CartographV4Client {
    private static final KeyMapping OPEN=new KeyMapping("key.cartograph_v4_dev.open",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_M,"key.categories.cartograph_v4_dev");
    private static V4MapSession session;
    private static boolean mapVisible;
    private static final V4HandheldMap HANDHELD=new V4HandheldMap();
    private static MapOpeningWarmup warmup;
    private static final DimensionCameras CAMERAS=new DimensionCameras();
    private static V4ClientPreferences preferences;
    public CartographV4Client(IEventBus modBus){
        V4UiTheme.init(FMLPaths.CONFIGDIR.get().resolve("cartograph-v4-ui-theme.txt"));
        preferences=new V4ClientPreferences(FMLPaths.CONFIGDIR.get().resolve("cartograph-v4-display.dat"));
        modBus.addListener((RegisterKeyMappingsEvent e)->e.register(OPEN));
        NeoForge.EVENT_BUS.addListener(CartographV4Client::tick);
        NeoForge.EVENT_BUS.addListener(CartographV4Client::shutdown);
        NeoForge.EVENT_BUS.addListener(CartographV4Client::rightClickItem);
        NeoForge.EVENT_BUS.addListener(CartographV4Client::renderHandheld);
    }
    private static void renderHandheld(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event){
        HANDHELD.draw(event.getGuiGraphics(),Minecraft.getInstance(),session);
    }
    private static void releaseSession(){
        HANDHELD.reset();
        if(session==null)return;
        preferences.update(session.preferences());
        preferences.expedite();
        CAMERAS.remember(session.dimension,session.camera);
        session.pages.suspend();session.close();session=null;warmup=null;mapVisible=false;CartographV4Dev.clearMapViewport();
    }
    private static void shutdown(GameShuttingDownEvent event){
        Minecraft mc=Minecraft.getInstance();
        // Detach any screen that can still draw from the session before closing its GPU resources.
        if(mc.screen instanceof V4MapScreen||mc.screen instanceof V4MapBookScreen||mc.screen instanceof V4ScaledScreen)mc.setScreen(null);
        releaseSession();
        preferences.close();
    }
    private static void rightClickItem(PlayerInteractEvent.RightClickItem event){
        if(!event.getLevel().isClientSide()||!event.getItemStack().is(MapBookRegistry.MAP_BOOK.get()))return;
        openMap(event.getItemStack());
    }
    /** The physical atlas has its own page reader; M retains the unrestricted world map. */
    private static void openMap(net.minecraft.world.item.ItemStack book){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.screen!=null)return;
        if(!CartographV4Dev.supportsSurface(mc.level)){
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("cartograph_v4.map.cave_unavailable"),true);
            return;
        }
        var server=mc.getSingleplayerServer();
        WorldIoService io=server==null?null:CartographV4Dev.localPresentation(server);
        if(io==null)return;
        String dimension=mc.level.dimension().location().toString();
        if(book!=null&&!MapBookData.bind(book,mc.player.getBlockX(),mc.player.getBlockZ(),dimension)){
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("cartograph_v4.book.wrong_dimension",MapBookData.dimension(book)),true);
            return;
        }
        // A portal/dimension transition can precede the next client tick.
        if(session!=null&&(session.io!=io||!session.dimension.equals(dimension)))releaseSession();
        if(session==null)session=new V4MapSession(io,dimension,preferences.current(),CAMERAS.recall(dimension));
        HANDHELD.reset();
        if(warmup!=null)warmup.opened();
        if(book!=null)mc.setScreen(new V4MapBookScreen(session,MapBookData.originPageX(book),MapBookData.originPageZ(book),MapBookData.pages(book),book==mc.player.getOffhandItem()?net.minecraft.world.InteractionHand.OFF_HAND:net.minecraft.world.InteractionHand.MAIN_HAND));
        else mc.setScreen(new V4MapScreen(session,mc.player.getX(),mc.player.getZ()));
        mapVisible=true;
    }
    private static void tick(ClientTickEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        WorldIoService io=server==null?null:CartographV4Dev.localPresentation(server);
        String dimension=mc.level==null?null:mc.level.dimension().location().toString();
        if(session!=null&&(io!=session.io||!session.dimension.equals(dimension))){
            if(mc.screen instanceof V4MapScreen||mc.screen instanceof V4MapBookScreen||mc.screen instanceof V4ScaledScreen)mc.setScreen(null);
            releaseSession();
        }
        CAMERAS.world(server);
        if(session==null&&mc.player!=null&&io!=null&&dimension!=null&&mc.screen==null&&CartographV4Dev.supportsSurface(mc.level)){
            session=new V4MapSession(io,dimension,preferences.current(),CAMERAS.recall(dimension));
            warmup=new MapOpeningWarmup();
        }
        boolean handheld=HANDHELD.eligible(mc,session);
        if(HANDHELD.active()&&!handheld){
            HANDHELD.reset();
            if(session!=null&&!(mc.screen instanceof V4MapScreen)&&!(mc.screen instanceof V4MapBookScreen))session.pages.suspend();
        }
        if(!handheld&&session!=null&&warmup!=null&&!warmup.finished()&&mc.player!=null&&mc.screen==null&&io.queued()<=4){
            warmup.tick(session.pages,()->{
                var camera=session.camera==null?new MapCamera(mc.player.getX(),mc.player.getY(),mc.player.getZ(),1,0,90):session.camera;
                int w=Math.max(1,mc.getWindow().getGuiScaledWidth()),h=Math.max(1,mc.getWindow().getGuiScaledHeight());
                int limit=camera.elevationDegrees()==90?384:64;
                var projection=new MapProjection(camera);
                double min=projection.minimumScale(w,h,mc.level.getMinBuildHeight(),mc.level.getMaxBuildHeight(),limit);
                double scale=Math.max(Math.max(3.0/1024,min),Math.min(16,camera.pixelsPerBlock()));
                if(scale!=camera.pixelsPerBlock())projection=new MapProjection(new MapCamera(camera.x(),camera.y(),camera.z(),scale,camera.yawDegrees(),camera.elevationDegrees()));
                var plan=projection.plan(w,h,mc.level.getMinBuildHeight(),mc.level.getMaxBuildHeight(),limit);
                return plan.keys();
            },true);
        }
        if(session!=null){
            boolean wasVisible=mapVisible;
            boolean visible=mc.screen instanceof V4MapScreen||mc.screen instanceof V4MapBookScreen;
            if(mapVisible&&!visible){session.pages.suspend();CartographV4Dev.clearMapViewport();}
            mapVisible=visible;
            // Pending durable annotation receipts must still be acknowledged
            // when the map or editor is closed.
            if(session.markers.busy())session.markers.tick();
            if(session.markers.snapshot!=null)session.layers.retainCustomMarkerCategories(
                session.markers.snapshot.categories().stream().map(com.wanstu.cartograph.v4.MarkerStore.CustomCategory::id).toList());
            if(session.regions.busy())session.regions.tick();
            if(visible||mc.screen instanceof V4ScaledScreen)preferences.update(session.preferences());
            else if(wasVisible)preferences.update(session.preferences());
        }
        preferences.tick();
        while(OPEN.consumeClick()){
            if(mc.player==null||io==null||dimension==null)continue;
            if(mc.screen instanceof V4MapScreen||mc.screen instanceof V4MapBookScreen){mc.setScreen(null);continue;}
            if(mc.screen!=null)continue;
            openMap(null);
        }
    }
}
