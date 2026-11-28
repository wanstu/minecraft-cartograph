package com.wanstu.cartograph.v4.neoforge;
import java.lang.reflect.*;
import java.util.*;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.platform.InputConstants;
import com.wanstu.cartograph.v4.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
final class EadmResourceCycles {
 static final Logger LOG=LogUtils.getLogger();
 static long start=System.nanoTime(),phase;
 static final long SEC=1000000000L;
 static int stage=-1,cycle,style,checks,deleted,maxPlanes,maxSlots,maxResident;
 static long maxMesh;
 static V4MapSession session;
 static V4MapScreen screen;
 static Field clientSession;
 static Method release,setCamera;
 static MapCamera base;
 static Object get(Object obj,String name)throws Exception{Field f=obj.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(obj);}
 static void install(){NeoForge.EVENT_BUS.addListener(EadmResourceCycles::tick);NeoForge.EVENT_BUS.addListener(EadmResourceCycles::frame);}
 static void step(int s){stage=s;phase=System.nanoTime();}
 static void fail(Throwable t){LOG.error("RESOURCE-QA FAIL",t);stage=99;Minecraft.getInstance().stop();}
 static void tick(ClientTickEvent.Post event){
  Minecraft mc=Minecraft.getInstance();
  if(stage==99)return;
  try{
   long now=System.nanoTime();
   if(now-start>480*SEC)throw new IllegalStateException("timeout stage="+stage+" cycle="+cycle);
   if(mc.player==null||mc.getSingleplayerServer()==null||mc.level==null)return;
   if(stage==-1){mc.options.pauseOnLostFocus=false;mc.options.renderDistance().set(6);mc.options.simulationDistance().set(5);step(0);return;}
   if(stage==0&&now-phase>10*SEC){KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));step(1);return;}
   if(stage==1&&mc.screen instanceof V4MapScreen m){
    screen=m;
    clientSession=CartographV4Client.class.getDeclaredField("session");clientSession.setAccessible(true);
    release=CartographV4Client.class.getDeclaredMethod("releaseSession");release.setAccessible(true);
    setCamera=V4MapScreen.class.getDeclaredMethod("setCamera",MapCamera.class);setCamera.setAccessible(true);
    session=(V4MapSession)clientSession.get(null);
    base=new MapCamera(mc.player.getX(),mc.player.getY(),mc.player.getZ(),1.0,0,90);
    style=0;step(2);
   }
   if(stage==2){
    if(mc.screen!=screen)mc.setScreen(screen);
    session.style=MapRaster.Style.values()[style];
    setCamera.invoke(screen,new MapCamera(base.x(),base.y(),base.z(),base.pixelsPerBlock(),style*30,(style%2==0)?90:45));
   }
   if(stage==3){
    if(cycle>=8){LOG.info("RESOURCE-QA PASS cycles={} checks={} deletedTextures={} maxPlanes={} maxSlots={} maxResident={} maxMeshBytes={}",cycle,checks,deleted,maxPlanes,maxSlots,maxResident,maxMesh);stage=99;mc.stop();return;}
    KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));step(1);
   }
  }catch(Throwable t){fail(t);}
 }
 static Set<Integer> textures(V4MapSession s)throws Exception{
  Set<Integer> ids=new HashSet<>();
  for(Object plane:((Map<?,?>)get(s,"planes")).values()){
   DynamicTexture tex=(DynamicTexture)get(plane,"texture");
   int id=tex.getId();if(!GL11.glIsTexture(id))throw new IllegalStateException("unallocated atlas");ids.add(id);
  }
  ResourceLocation icon=(ResourceLocation)get(s.icons,"id");
  if(icon!=null){int id=Minecraft.getInstance().getTextureManager().getTexture(icon).getId();if(!GL11.glIsTexture(id))throw new IllegalStateException("unallocated icon");ids.add(id);}
  return ids;
 }
 static void frame(RenderFrameEvent.Post event){
  if(stage!=2)return;
  try{
   if(Minecraft.getInstance().screen!=screen)return;
   if(System.nanoTime()-phase<2*SEC||session.drawCalls()==0||session.exactPages()==0||session.style!=MapRaster.Style.values()[style])return;
   var planes=(Map<?,?>)get(session,"planes");var slots=(MapAtlasSlots)get(session,"slots");var meshes=(RetainedGroups<?,?>)get(session,"meshes");var metrics=session.pages.metrics();
   if(planes.size()>3||slots.size()>512||metrics.resident()>512||metrics.pending()>4||meshes.bytes()>32L*1024*1024||meshes.size()>128)throw new IllegalStateException("budget exceeded");
   maxPlanes=Math.max(maxPlanes,planes.size());maxSlots=Math.max(maxSlots,slots.size());maxResident=Math.max(maxResident,metrics.resident());maxMesh=Math.max(maxMesh,meshes.bytes());checks++;
   if(++style<5){phase=System.nanoTime();return;}
   var ids=textures(session);if(ids.size()<3)throw new IllegalStateException("insufficient allocated textures");
   Minecraft.getInstance().setScreen(null);release.invoke(null);
   if(clientSession.get(null)!=null||!planes.isEmpty()||slots.size()!=0||meshes.size()!=0||meshes.bytes()!=0||session.pages.metrics().resident()!=0||session.pages.metrics().pending()!=0||get(session.icons,"id")!=null)throw new IllegalStateException("resources retained");
   for(int id:ids){if(GL11.glIsTexture(id))throw new IllegalStateException("GL texture still live "+id);deleted++;}
   LOG.info("RESOURCE-QA cycle={} freedTextures={} cacheEmpty=true heapUsed={}MiB",++cycle,ids.size(),(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576);
   session=null;screen=null;step(3);
  }catch(Throwable t){fail(t);}
 }
}
