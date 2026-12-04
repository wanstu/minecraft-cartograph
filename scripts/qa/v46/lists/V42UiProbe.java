package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import java.util.*;
final class V42UiProbe {
 static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("cartograph.v4.qa");
 static int stage,delay;static long start;
 static MarkerStore.Snapshot markers;static NamedRegionStore.Snapshot regions;
 static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
 static Button button(Screen s,String key){return s.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->b.getMessage().equals(Component.translatable("cartograph_v4.manager."+key))).findFirst().orElseThrow();}
 static List<String> rows(Screen s,String prefix){return s.children().stream().filter(Button.class::isInstance).map(Button.class::cast).map(b->b.getMessage().getString()).filter(t->t.startsWith(prefix)).toList();}
 static void shot(Minecraft mc,String n){Screenshot.grab(mc.gameDirectory,n,mc.getMainRenderTarget(),m->LOG.info("V46LIST screenshot {}",m.getString()));}
 static String markerName(int i){return "标点-"+String.format(Locale.ROOT,"%03d",i)+"-长名称测试-工业区与运输线路连接节点";}
 static String regionName(int i){return "区域-"+String.format(Locale.ROOT,"%03d",i)+"-长名称测试-大型文明城市规划范围";}
 static void tick(Minecraft mc,WorldIoService io,V4MapSession s,V4HandheldMap hud){
  if(mc.player==null||io==null||s==null)return;
  if(start==0)start=System.nanoTime();
  if(System.nanoTime()-start>180_000_000_000L)throw new AssertionError("V46LIST timeout "+stage);
  if(stage==0&&mc.screen==null&&s.markers.snapshot!=null&&!s.markers.busy()&&s.regions.snapshot!=null&&!s.regions.busy()&&++delay>=30){
   markers=s.markers.snapshot;regions=s.regions.snapshot;
   List<MarkerStore.Marker> m=new ArrayList<>();List<NamedRegion> r=new ArrayList<>();
   for(int i=0;i<64;i++)m.add(new MarkerStore.Marker(UUID.randomUUID(),-1900+i,280,10760+i,markerName(i),"fixture",MarkerStore.Icon.POINT,0xffaa55,MarkerStore.Category.values()[i%7]));
   for(int i=0;i<48;i++)r.add(new NamedRegion(UUID.randomUUID(),-1900+i,10760+i,-1890+i,10770+i,regionName(i),"fixture",0x88aa55));
   // Client-only synthetic snapshots: never call change/reload/restore/purge on these UUIDs.
   s.markers.snapshot=new MarkerStore.Snapshot(markers.revision(),m.subList(0,48),m.subList(48,64));
   s.regions.snapshot=new NamedRegionStore.Snapshot(regions.revision(),r.subList(0,36),r.subList(36,48));
   KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));stage=1;return;
  }
  if(stage==1&&mc.screen instanceof V4MapScreen map){
   mc.setScreen(new V4MarkerManager(map,s));stage=2;delay=0;return;
  }
  if(stage==2&&mc.screen instanceof V4MarkerManager manager&&++delay>=15){
   check(manager.width<=330&&manager.height<=300,"narrow "+manager.width+"x"+manager.height);
   var all=new ArrayList<String>();var first=rows(manager,"标点-");check(!first.isEmpty()&&first.size()<=8,"bounded rows");
   check(!button(manager,"previous").active&&button(manager,"next").active,"first nav");
   shot(mc,"v46-lists-markers.png");all.addAll(first);
   while(button(manager,"next").active){
    manager.mouseScrolled(100,100,0,-1);all.addAll(rows(manager,"标点-"));check(all.size()<=48,"loop");
   }
   check(all.size()==48&&new HashSet<>(all).size()==48,"all 48 markers exactly once");
   check(button(manager,"previous").active&&!button(manager,"next").active,"last nav");
   manager.mouseScrolled(100,100,0,-1);check(rows(manager,"标点-").getLast().equals(markerName(47)),"end clamp");
   manager.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b->b.getMessage().getString().contains(Component.translatable("cartograph_v4.manager.all_categories").getString())).findFirst().orElseThrow().onPress();
   var filtered=new ArrayList<String>();filtered.addAll(rows(manager,"标点-"));
   while(button(manager,"next").active){button(manager,"next").onPress();filtered.addAll(rows(manager,"标点-"));}
   check(filtered.size()==7&&filtered.stream().allMatch(t->{int i=Integer.parseInt(t.substring(3,6));return i%7==0;}),"category filtered");
   button(manager,"active").onPress();
   var trash=new ArrayList<String>();trash.addAll(rows(manager,"标点-"));
   while(button(manager,"next").active){button(manager,"next").onPress();trash.addAll(rows(manager,"标点-"));}
   check(trash.size()==3&&new HashSet<>(trash).size()==3,"filtered trash");
   LOG.info("V46LIST MARKERS PASS active={} filtered={} trash={}",all.size(),filtered.size(),trash.size());
   manager.onClose();stage=3;delay=0;return;
  }
  if(stage==3&&mc.screen instanceof V4MapScreen map){mc.setScreen(new V4RegionManager(map,s.regions));stage=4;delay=0;return;}
  if(stage==4&&mc.screen instanceof V4RegionManager manager&&++delay>=15){
   shot(mc,"v46-lists-regions.png");var all=new ArrayList<String>();all.addAll(rows(manager,"区域-"));
   check(!button(manager,"previous").active,"first nav");
   while(button(manager,"next").active){manager.mouseScrolled(100,100,0,-1);all.addAll(rows(manager,"区域-"));check(all.size()<=36,"loop");}
   check(all.size()==36&&new HashSet<>(all).size()==36,"all 36 regions");
   button(manager,"active").onPress();var trash=new ArrayList<String>();trash.addAll(rows(manager,"区域-"));
   while(button(manager,"next").active){button(manager,"next").onPress();trash.addAll(rows(manager,"区域-"));}
   check(trash.size()==12&&new HashSet<>(trash).size()==12,"all trash");
   LOG.info("V46LIST REGIONS PASS active={} trash={}",all.size(),trash.size());
   manager.onClose();s.markers.snapshot=markers;s.regions.snapshot=regions;
   LOG.info("V46LIST ALL COMPLETE restored client snapshots");stage=5;mc.stop();
  }
 }
}
