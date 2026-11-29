package com.wanstu.cartograph.v4.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;

/** QA-only entrypoint: never packaged into the production JAR. */
final class GpuMapQa {
    static final org.slf4j.Logger LOG=LogUtils.getLogger();
    static final long SEC=1_000_000_000L;
    static final long started=System.nanoTime();
    static int stage=-1,actions,blackSamples,pixelSamples,zeroDraw,zeroCovered,frames;
    static long phase,previous,lastAction;
    static final ArrayList<Long> intervals=new ArrayList<>();
    static Field sessionField;
    static void install(){
        if(!Boolean.getBoolean("cartograph.qa.gpu"))throw new IllegalStateException("QA-only jar");
        NeoForge.EVENT_BUS.addListener(GpuMapQa::tick);
        NeoForge.EVENT_BUS.addListener(GpuMapQa::render);
    }
    static void begin(int next){
        stage=next;phase=lastAction=System.nanoTime();previous=0;actions=frames=zeroDraw=zeroCovered=blackSamples=pixelSamples=0;
        intervals.clear();LOG.info("GPU-QA phase={}",next);
    }
    static V4MapSession session(V4MapScreen map)throws Exception{
        if(sessionField==null){sessionField=V4MapScreen.class.getDeclaredField("session");sessionField.setAccessible(true);}
        return (V4MapSession)sessionField.get(map);
    }
    static void report(String label){
        var sorted=intervals.stream().mapToLong(Long::longValue).sorted().toArray();
        double mean=Arrays.stream(sorted).average().orElse(0)/1e6;
        LOG.info("GPU-QA result {} frames={} intervals={} meanMs={} p95Ms={} maxMs={} actions={} zeroDraw={} zeroCovered={} pixelSamples={} blackSamples={}",
            label,frames,sorted.length,mean,sorted.length==0?0:sorted[(int)((sorted.length-1)*.95)]/1e6,
            sorted.length==0?0:sorted[sorted.length-1]/1e6,actions,zeroDraw,zeroCovered,pixelSamples,blackSamples);
    }
    static void shot(Minecraft mc,String name)throws Exception{
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            image.writeToFile(mc.gameDirectory.toPath().resolve(name+".png"));
        }
    }
    static void tick(ClientTickEvent.Post event){
        if(stage==99)return;
        Minecraft mc=Minecraft.getInstance();long now=System.nanoTime();
        try{
            if(now-started>270*SEC)throw new IllegalStateException("QA timeout "+stage);
            if(mc.player==null||mc.getSingleplayerServer()==null)return;
            if(stage==-1){
                if(!mc.gameDirectory.toPath().toString().contains("gpu-fullpack-0971104"))throw new IllegalStateException("not isolated QA");
                mc.options.pauseOnLostFocus=false;
                LOG.info("GPU-QA renderer={} vendor={} version={} renderDistance={} simDistance={}",GL11.glGetString(GL11.GL_RENDERER),GL11.glGetString(GL11.GL_VENDOR),GL11.glGetString(GL11.GL_VERSION),mc.options.renderDistance().get(),mc.options.simulationDistance().get());
                begin(0);return;
            }
            long elapsed=now-phase;
            if(stage==0){
                if(elapsed>=5*SEC&&mc.screen==null){
                    KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));begin(1);
                }else if(elapsed>15*SEC)throw new IllegalStateException("world UI blocked");
                return;
            }
            if(!(mc.screen instanceof V4MapScreen map)){
                if(stage==1&&elapsed<5*SEC)return;
                throw new IllegalStateException("map not open "+stage);
            }
            switch(stage){
                case 1->{if(elapsed>=8*SEC){shot(mc,"gpu-near");report("warmup");begin(2);}}
                case 2->{if(elapsed>=10*SEC){report("idle-no-readback");begin(3);}}
                case 3->{
                    if(elapsed>=10*SEC){shot(mc,"gpu-motion");report("motion-no-readback");begin(4);break;}
                    if(now-lastAction>=250_000_000L){
                        double x=map.width*.60,y=map.height*.60,dx=(actions%8<4?24:-24),dy=(actions%3-1)*8;
                        map.mouseClicked(x,y,0);map.mouseDragged(x+dx,y+dy,0,dx,dy);map.mouseReleased(x+dx,y+dy,0);
                        if(actions%4==0)map.mouseScrolled(x,y,0,actions%8==0?-1:1);
                        if(actions%8==0)map.keyPressed(GLFW.GLFW_KEY_1+(actions/8)%5,0,0);
                        actions++;lastAction=now;
                    }
                }
                case 4->{
                    // Separate per-render-frame readback window from the performance phases.
                    if(elapsed>=8*SEC){report("visual-every-frame");shot(mc,"gpu-visual");begin(5);break;}
                    if(now-lastAction>=350_000_000L){
                        double x=map.width*.60,y=map.height*.60;
                        map.mouseScrolled(x,y,0,actions%6<3?-1:1);actions++;lastAction=now;
                    }
                }
                case 5->{
                    if(actions==0){map.keyPressed(GLFW.GLFW_KEY_T,0,0);map.keyPressed(GLFW.GLFW_KEY_T,0,0);map.keyPressed(GLFW.GLFW_KEY_Q,0,0);actions++;}
                    if(elapsed>=10*SEC){shot(mc,"gpu-relief");report("relief-no-readback");map.keyPressed(GLFW.GLFW_KEY_N,0,0);begin(6);}
                }
                case 6->{
                    if(actions==0){
                        for(int i=0;i<24;i++)map.mouseScrolled(map.width*.5,map.height*.5,0,-1);
                        actions=24;
                    }
                    if(elapsed>=10*SEC){shot(mc,"gpu-far");report("far-no-readback");LOG.info("GPU-QA PASS completed stages");stage=99;mc.stop();}
                }
            }
        }catch(Throwable e){LOG.error("GPU-QA FAIL stage="+stage,e);stage=99;mc.stop();}
    }
    static void render(RenderFrameEvent.Post e){
        if(stage<1||stage>6)return;
        Minecraft mc=Minecraft.getInstance();
        if(!(mc.screen instanceof V4MapScreen map))return;
        try{
            long now=System.nanoTime();
            if(previous!=0&&intervals.size()<10000)intervals.add(now-previous);
            previous=now;frames++;
            V4MapSession s=session(map);
            if(s.drawCalls()==0)zeroDraw++;
            if(s.exactPages()==0&&s.fallbackPages()==0)zeroCovered++;
            if(stage==4){
                try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    int w=image.getWidth(),h=image.getHeight();boolean dark=false;
                    for(int y=h/3;y<h*5/6&&!dark;y+=4)for(int x=w/8;x<w*7/8;x+=4){
                        int p=image.getPixelRGBA(x,y);
                        if((p&255)<20&&((p>>>8)&255)<20&&((p>>>16)&255)<20){dark=true;break;}
                    }
                    pixelSamples++;
                    if(dark){
                        blackSamples++;
                        if(blackSamples<=3)image.writeToFile(mc.gameDirectory.toPath().resolve("gpu-dark-"+blackSamples+".png"));
                    }
                }
            }
        }catch(Throwable ex){LOG.error("GPU-QA FAIL render",ex);stage=99;mc.stop();}
    }
}
