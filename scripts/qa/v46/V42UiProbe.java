package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import java.util.concurrent.*;
final class V42UiProbe {
 static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("cartograph.v4.qa");
 static int stage,delay;static long start;static ItemStack original=ItemStack.EMPTY;static volatile boolean done;
 static final boolean NARROW=Boolean.getBoolean("cartograph.v4.qa.narrow");
 static final String NAME="地图册验收-"+UUID.randomUUID().toString().substring(0,8);
 static CompletableFuture<MarkerStore.Snapshot> pending;
 static int bx,bz,oldMask,oldCategories,drawStart;static UUID id; static MarkerStore.Marker created;
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void shot(Minecraft mc,String f){Screenshot.grab(mc.gameDirectory,NARROW?f.replace("v46-alpha7-","v46-rc1-narrow-"):f,mc.getMainRenderTarget(),m->LOG.info("V46QA screenshot {}",m.getString()));}
 static void tick(Minecraft mc,WorldIoService io,V4MapSession session,V4HandheldMap hud){
  if(mc.player==null||io==null||session==null)return;
  if(start==0)start=System.nanoTime();
  if(System.nanoTime()-start>180_000_000_000L)throw new AssertionError("V46QA timeout "+stage);
  var server=mc.getSingleplayerServer();var pid=mc.player.getUUID();var stack=mc.player.getMainHandItem();
  if(stage==0&&mc.screen==null&&++delay>=30){
   server.execute(()->{
    var p=server.getPlayerList().getPlayer(pid);original=p.getMainHandItem().copy();
    var book=MapBookRegistry.MAP_BOOK.get().getDefaultInstance();MapBookData.bind(book,p.getBlockX(),p.getBlockZ(),p.level().dimension().location().toString());
    CustomData.update(DataComponents.CUSTOM_DATA,book,t->{t.putInt("cartograph_v4_ink_tenths",2);t.putInt("cartograph_v4_glow_tenths",10);});
    p.setItemInHand(InteractionHand.MAIN_HAND,book);p.containerMenu.broadcastChanges();done=true;
   });stage=1;return;
  }
  if(stage==1&&done&&stack.is(MapBookRegistry.MAP_BOOK.get())&&MapBookData.ink(stack).drawnChunks()==2&&session.markers.snapshot!=null&&!session.markers.busy()){
   oldMask=session.layers.mask();oldCategories=session.layers.markerCategoryMask();
   if(!session.layers.visible(MapLayers.Layer.MARKERS))session.layers.toggle(MapLayers.Layer.MARKERS);
   session.layers.restoreMarkerCategories(MarkerStore.ALL_CATEGORIES);
   drawStart=hud.draws();stage=20;delay=0;return;
  }
  if(stage==20&&hud.active()&&hud.page()==0&&hud.draws()>drawStart+8&&++delay>=15){
   shot(mc,"v46-alpha7-hud.png");LOG.info("V46QA HUD PASS page={} draws={}",hud.page(),hud.draws());
   mc.gameMode.useItem(mc.player,InteractionHand.MAIN_HAND);stage=2;delay=0;return;
  }
  if(stage==2&&mc.screen instanceof V4MapBookScreen screen&&++delay>=40){
   var l=MapBookReaderLayout.of(screen.width,screen.height,true);int side=l.page().w(),left=l.page().x(),top=l.page().y();
   if(NARROW)check(screen.width<=330&&screen.height<=300,"actual narrow viewport "+screen.width+"x"+screen.height);
   check(l.resources().h()==16,"compact resource strip "+screen.width+"x"+screen.height);
   shot(mc,"v46-alpha7-compact.png");LOG.info("V46QA COMPACT PASS {}x{} page={}",screen.width,screen.height,side);
   var b=MapBookPageLayout.bounds(MapBookData.originPageX(stack),MapBookData.originPageZ(stack),0);long mask=MapBookData.ink(stack).pageMask(0);
   int unpaid=Long.numberOfTrailingZeros(~mask),paid=Long.numberOfTrailingZeros(mask);
   int ux=unpaid%8*16+8,uz=unpaid/8*16+8;
   screen.mouseClicked(left+(ux+.5)*side/128.,top+(uz+.5)*side/128.,1);
   check(mc.screen==screen,"unpaid click refused");
   pending=V4BookMarkerAction.create(server,pid,InteractionHand.MAIN_HAND,session.dimension,MapBookData.originPageX(stack),MapBookData.originPageZ(stack),0,(int)b.minX()+ux,(int)b.minZ()+uz,NAME,"",MarkerStore.Icon.POINT,0xffcc55,MarkerStore.Category.GENERAL);
   int px=paid%8*16+8,pz=paid/8*16+8;bx=(int)b.minX()+px;bz=(int)b.minZ()+pz;
   screen.mouseClicked(left+(px+.5)*side/128.,top+(pz+.5)*side/128.,1);
   check(mc.screen instanceof V4BookMarkerEditor,"paid click opens editor");stage=3;delay=0;return;
  }
  if(stage==3&&mc.screen instanceof V4BookMarkerEditor editor&&pending.isDone()&&++delay>=20){
   check(pending.isCompletedExceptionally(),"server unpaid rejection");
   var field=editor.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
   field.setValue(NAME);
   editor.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->b.getMessage().equals(net.minecraft.network.chat.Component.translatable("cartograph_v4.book.create_normal"))).findFirst().orElseThrow().onPress();
   shot(mc,"v46-alpha7-editor.png");
   var save=editor.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->b.getMessage().equals(V4AnnotationPanel.label("save"))).findFirst().orElseThrow();
   check(save.visible&&save.active,"visible save button");
   save.onPress();stage=4;delay=0;return;
  }
  if(stage==4&&mc.screen instanceof V4MapBookScreen&&MapBookData.glow(stack).balance()==0&&++delay>=30){
   var marker=session.markers.snapshot.active().stream().filter(m->m.name().equals(NAME)).findFirst().orElseThrow();
   check(marker.x()==bx&&marker.z()==bz,"correct saved coordinates");id=marker.id();
   check(MapBookData.ink(stack).balance()==0&&MapBookData.ink(stack).drawnChunks()==2&&MapBookData.glow(stack).balance()==0&&MapBookData.glow(stack).markers().contains(id),"direct glow exact debit");
   shot(mc,"v46-alpha7-created.png");LOG.info("V46QA CREATE PASS id={} at {},{},{}",id,marker.x(),marker.y(),marker.z());
   created=marker;
   pending=V4BookMarkerAction.create(server,pid,InteractionHand.MAIN_HAND,session.dimension,MapBookData.originPageX(stack),MapBookData.originPageZ(stack),0,bx,bz,NAME+"-拒绝","",MarkerStore.Icon.POINT,0xffcc55,MarkerStore.Category.GENERAL,true);
   stage=8;delay=0;return;
  }
  if(stage==8&&mc.screen instanceof V4MapBookScreen screen&&pending.isDone()&&++delay>=20){
   check(pending.isCompletedExceptionally(),"insufficient glow rejected");
   clickMarker(screen,stack);check(mc.screen instanceof V4BookMarkerEditor,"edit opens");stage=9;delay=0;return;
  }
  if(stage==9&&mc.screen instanceof V4BookMarkerEditor editor&&++delay>=10){
   var field=editor.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
   check(field.getValue().equals(NAME),"original name loaded");field.setValue(NAME+"-编辑");
   press(editor,"save");stage=10;delay=0;return;
  }
  if(stage==10&&mc.screen instanceof V4MapBookScreen screen&&++delay>=20){
   var edited=session.markers.snapshot.active().stream().filter(m->m.id().equals(id)).findFirst().orElseThrow();
   check(edited.name().equals(NAME+"-编辑")&&edited.x()==bx&&edited.z()==bz&&edited.y()==created.y(),"edit preserves identity and coords");
   check(MapBookData.glow(stack).balance()==0&&MapBookData.glow(stack).markers().contains(id),"ordinary edit free");
   pending=V4BookMarkerAction.change(server,pid,InteractionHand.MAIN_HAND,session.dimension,MapBookData.originPageX(stack),MapBookData.originPageZ(stack),0,created,new MarkerStore.Change(MarkerStore.Action.DELETE,id,null));
   clickMarker(screen,stack);check(mc.screen instanceof V4BookMarkerEditor,"reopen edited marker");stage=11;delay=0;return;
  }
  if(stage==11&&mc.screen instanceof V4BookMarkerEditor editor&&pending.isDone()&&++delay>=10){
   check(pending.isCompletedExceptionally(),"stale draft refused");
   check(editor.children().stream().filter(Button.class::isInstance).map(Button.class::cast).anyMatch(b->b.getMessage().equals(net.minecraft.network.chat.Component.translatable("cartograph_v4.book.glow_enabled",V4BookConfig.glow().charge()/10.0))),"glow entitlement retained");
   stage=13;delay=0;return;
  }
  if(stage==13&&mc.screen instanceof V4BookMarkerEditor editor&&++delay>=10){
   press(editor,"delete");check(mc.screen==editor,"delete confirmation");
   press(editor,"confirm");stage=14;delay=0;return;
  }
  if(stage==14&&mc.screen instanceof V4MapBookScreen&&++delay>=20){
   check(session.markers.snapshot.active().stream().noneMatch(m->m.id().equals(id))&&session.markers.snapshot.trash().stream().anyMatch(m->m.id().equals(id)),"soft delete");
   check(MapBookData.glow(stack).balance()==0,"no duplicate debit");
   LOG.info("V46QA EDIT GLOW DELETE PASS");
   pending=io.markers(session.dimension).thenCompose(s->io.changeMarker(session.dimension,s.revision(),new MarkerStore.Change(MarkerStore.Action.PURGE,id,null)));
   mc.setScreen(null);
   server.execute(()->{var p=server.getPlayerList().getPlayer(pid);p.setItemInHand(InteractionHand.MAIN_HAND,original);p.containerMenu.broadcastChanges();});
   stage=5;return;
  }
  if(stage==5&&pending.isDone()&&ItemStack.isSameItemSameComponents(stack,original)&&stack.getCount()==original.getCount()){
   session.markers.snapshot=pending.join();session.layers.restore(oldMask,session.layers.categoryMask());session.layers.restoreMarkerCategories(oldCategories);
   KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));stage=6;return;
  }
  if(stage==6&&mc.screen instanceof V4MapScreen map){
   mc.setScreen(new V4MarkerManager(map,session));stage=30;delay=0;return;
  }
  if(stage==30&&mc.screen instanceof V4MarkerManager manager&&++delay>=15){
   check(manager.children().stream().filter(Button.class::isInstance).allMatch(V4UiButton.class::isInstance),"marker manager themed buttons");
   shot(mc,"v46-alpha7-marker-manager.png");manager.onClose();stage=31;delay=0;return;
  }
  if(stage==31&&mc.screen instanceof V4MapScreen map){
   mc.setScreen(new V4RegionManager(map,session.regions));stage=32;delay=0;return;
  }
  if(stage==32&&mc.screen instanceof V4RegionManager manager&&++delay>=15){
   check(manager.children().stream().filter(Button.class::isInstance).allMatch(V4UiButton.class::isInstance),"region manager themed buttons");
   shot(mc,"v46-alpha7-region-manager.png");manager.onClose();LOG.info("V46QA ALL COMPLETE");stage=7;mc.stop();
  }
 }
 static void press(V4BookMarkerEditor e,String key){
  e.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->b.getMessage().equals(V4AnnotationPanel.label(key))).findFirst().orElseThrow().onPress();
 }
 static void clickMarker(V4MapBookScreen screen,ItemStack stack){
  var l=MapBookReaderLayout.of(screen.width,screen.height,true);int side=l.page().w(),left=l.page().x(),top=l.page().y();
  var b=MapBookPageLayout.bounds(MapBookData.originPageX(stack),MapBookData.originPageZ(stack),0);
  int x=Math.max(left+6,Math.min(left+side-6,left+(int)Math.round((bx+.5-b.minX())*side/128.))),y=Math.max(top+6,Math.min(top+side-6,top+(int)Math.round((bz+.5-b.minZ())*side/128.)));
  screen.mouseClicked(x,y,1);
 }
}
