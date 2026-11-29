package com.wanstu.cartograph.qa;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import java.nio.file.Files;
import java.util.Arrays;

/** Independent, disposable QA mod: identical binary for baseline and candidate. */
@Mod(value="cartograph_matched_qa", dist=Dist.CLIENT)
public final class MatchedPerformanceQa {
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    private static final long SECOND=1_000_000_000L;
    private static final String MAP="com.wanstu.cartograph.v4.neoforge.V4MapScreen";
    private final boolean candidate;
    private final long warmupSeconds;
    private final long started=System.nanoTime();
    private int stage=-1;
    private long phaseStart, previousFrame;
    private volatile Window window;
    // Server thread only.
    private long tickStart;
    private Window tickWindow;

    public MatchedPerformanceQa() {
        String mode=System.getProperty("cartograph.qa.matched","");
        if (!mode.equals("baseline") && !mode.equals("candidate"))
            throw new IllegalStateException("QA mode required");
        candidate=mode.equals("candidate");
        String profile=System.getProperty("cartograph.qa.profile","cold");
        warmupSeconds=switch(profile){
            case "cold" -> 30;
            case "settled" -> 360;
            default -> throw new IllegalStateException("Unknown QA profile");
        };
        var root=FMLPaths.GAMEDIR.get().toAbsolutePath().normalize();
        if (!root.getFileName().toString().startsWith("cartograph-matched-qa-")
                || !Files.isRegularFile(root.resolve(".disposable-cartograph-qa")))
            throw new IllegalStateException("Disposable matched QA directory required");
        if (ModList.get().isLoaded("cartograph_v4_dev")!=candidate)
            throw new IllegalStateException("Cartograph V4 presence does not match QA mode");
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::render);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,this::beforeTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,this::afterTick);
    }
    private void begin(int next, String name) {
        stage=next; phaseStart=System.nanoTime(); previousFrame=0;
        window=name==null?null:new Window(name);
        LOG.info("MATCHED-QA begin stage={} name={}", next, name);
    }
    private void finish() {
        Window finished=window; window=null;
        if(finished==null) throw new IllegalStateException("no measurement window");
        finished.report((System.nanoTime()-phaseStart)/1e9);
    }
    private boolean world(Minecraft mc) { return mc.screen==null; }
    private boolean map(Minecraft mc) {
        return mc.screen!=null && MAP.equals(mc.screen.getClass().getName());
    }
    private void clientTick(ClientTickEvent.Post event) {
        if(stage==99)return;
        Minecraft mc=Minecraft.getInstance();
        try {
            long now=System.nanoTime();
            if(now-started>(warmupSeconds+270)*SECOND)throw new IllegalStateException("QA timeout stage="+stage);
            if(mc.player==null||mc.getSingleplayerServer()==null){
                if(stage>=0)throw new IllegalStateException("world disconnected");
                return;
            }
            if(stage==-1){
                if(!world(mc))return;
                mc.options.pauseOnLostFocus=false;
                LOG.info("MATCHED-QA config mode={} renderer={} render={} sim={} fps={} vsync={}",
                    candidate?"candidate":"baseline",GL11.glGetString(GL11.GL_RENDERER),
                    mc.options.renderDistance().get(),mc.options.simulationDistance().get(),
                    mc.options.framerateLimit().get(),mc.options.enableVsync().get());
                LOG.info("MATCHED-QA warmup seconds={}",warmupSeconds);
                begin(0,null);return;
            }
            long elapsed=now-phaseStart;
            switch(stage){
                case 0 -> {
                    if(!world(mc))throw new IllegalStateException("warmup UI interrupted");
                    if(elapsed>=warmupSeconds*SECOND)begin(1,"world-first");
                }
                case 1 -> {
                    if(!world(mc))throw new IllegalStateException("world-first interrupted");
                    if(elapsed>=20*SECOND){
                        finish();
                        if(candidate)KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_M));
                        begin(2,null);
                    }
                }
                case 2 -> {
                    if(elapsed>=8*SECOND){
                        if(candidate?!map(mc):!world(mc))throw new IllegalStateException("second view not ready");
                        begin(3,"second");
                    }
                }
                case 3 -> {
                    if(candidate?!map(mc):!world(mc))throw new IllegalStateException("second view interrupted");
                    if(elapsed>=20*SECOND){
                        finish();
                        if(candidate)mc.screen.onClose();
                        begin(4,null);
                    }
                }
                case 4 -> {
                    if(elapsed>=8*SECOND){
                        if(!world(mc))throw new IllegalStateException("world return not ready");
                        begin(5,"world-return");
                    }
                }
                case 5 -> {
                    if(!world(mc))throw new IllegalStateException("world-return interrupted");
                    if(elapsed>=20*SECOND){
                        finish(); LOG.info("MATCHED-QA PASS mode={}",candidate?"candidate":"baseline");
                        stage=99;mc.stop();
                    }
                }
            }
        }catch(Throwable ex){window=null;stage=99;LOG.error("MATCHED-QA FAIL",ex);mc.stop();}
    }
    private void render(RenderFrameEvent.Post event){
        Window current=window;
        if(current==null)return;
        long now=System.nanoTime();
        if(previousFrame!=0)current.frame(now-previousFrame);
        previousFrame=now;
    }
    private void beforeTick(ServerTickEvent.Pre event){
        tickWindow=window;tickStart=System.nanoTime();
    }
    private void afterTick(ServerTickEvent.Post event){
        Window current=tickWindow;tickWindow=null;
        if(current!=null&&current==window)current.tick(System.nanoTime()-tickStart);
    }
    private static final class Window {
        final String name;
        final long[] frames=new long[24000],ticks=new long[2048];
        int nf,nt;boolean overflow,closed;
        Window(String name){this.name=name;}
        synchronized void frame(long ns){if(closed)return;if(nf==frames.length)overflow=true;else frames[nf++]=ns;}
        synchronized void tick(long ns){if(closed)return;if(nt==ticks.length)overflow=true;else ticks[nt++]=ns;}
        synchronized void report(double seconds){
            closed=true;
            if(overflow||nf<20||nt<20||seconds<20||seconds>25)
                throw new IllegalStateException("incomplete window "+name+" frames="+nf+" ticks="+nt+" seconds="+seconds);
            Arrays.sort(frames,0,nf);Arrays.sort(ticks,0,nt);
            int over50=0;for(int i=0;i<nt;i++)if(ticks[i]>50_000_000L)over50++;
            LOG.info("MATCHED-QA result phase={} seconds={} frameN={} frameMeanMs={} frameP95Ms={} frameP99Ms={} frameMaxMs={} tickN={} tickMeanMs={} tickP95Ms={} tickP99Ms={} tickMaxMs={} ticksOver50={}",
                name,seconds,nf,mean(frames,nf),pct(frames,nf,.95),pct(frames,nf,.99),pct(frames,nf,1),
                nt,mean(ticks,nt),pct(ticks,nt,.95),pct(ticks,nt,.99),pct(ticks,nt,1),over50);
        }
        static double mean(long[] a,int n){long sum=0;for(int i=0;i<n;i++)sum+=a[i];return sum/(n*1e6);}
        static double pct(long[] a,int n,double q){return a[(int)Math.ceil(n*q)-1]/1e6;}
    }
}
