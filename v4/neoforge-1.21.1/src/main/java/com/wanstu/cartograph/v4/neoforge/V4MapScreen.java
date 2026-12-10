package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.Marker;
import com.wanstu.cartograph.v4.MapLayers.Layer;
import com.wanstu.cartograph.v4.MapHudLayout.Action;
import com.wanstu.cartograph.v4.MapViewOptions.Choice;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** One camera for flat and raised maps; angle changes never alter geography. */
final class V4MapScreen extends Screen {
    private static final org.slf4j.Logger TIMING_LOG=org.slf4j.LoggerFactory.getLogger("cartograph.v4.frames");
    private final MapFrameTiming frameTiming=Boolean.getBoolean("cartograph.v4.frameTiming")?new MapFrameTiming():null;
    private int slowOverlayReports;
    private long hudTextNanos,hudControlsNanos,hudIconsNanos,hudTooltipNanos;
    private final V4MapSession session;
    private final V4LayerPanel layerPanel;
    private final V4DisplayPanel displayPanel;
    private final V4ViewPanel viewPanel=new V4ViewPanel();
    private final V4ContextMenu contextMenu=new V4ContextMenu();
    private final MapHudLayout.Gesture gesture=new MapHudLayout.Gesture();
    private final MapOrbitGesture orbit=new MapOrbitGesture(0);
    private boolean toolMenuOpen;
    private MapHudLayout hud;
    private int hudWidth,hudHeight;
    private double hudScale;
    private MapDisplaySettings.Ui ui(){return MapDisplaySettings.Ui.of(session.display,width,height);}
    MapDisplaySettings displaySettings(){return session.display;}
    private boolean diagnostics,hudDiagnostics;
    private MapCamera camera,lastCamera;
    private MapProjection projection;
    private MapViewport.Plan plan;
    private MapQualityBenchmark qualityBenchmark;
    private int plannedModelPixels=-1;
    private MapCamera benchmarkCamera,benchmarkOriginal;
    private List<MapCamera> benchmarkViews=List.of();
    private int benchmarkStage=-1;
    private int benchmarkWidth,benchmarkHeight,benchmarkExact=-1,benchmarkFallback=-1;
    private final MapProjection.MinimumScaleCache zoomLimit=new MapProjection.MinimumScaleCache();
    private int lastWidth,lastHeight;
    private MapRayPicker.Hit picked,hoverHit;
    private final MapCursorProbe cursorProbe;
    private MapCursorProbe.Detail hoverDetail;
    private long hoverSampleTime;
    private MapCamera hoverCamera;
    private int hoverX,hoverY;
    private record DrawnMarker(Marker marker,int x,int y,int radius){}
    private final List<DrawnMarker> drawnMarkers=new ArrayList<>();
    private final MapLabelLayout labelLayout=new MapLabelLayout();
    private final V5RegionFillLayer regionFill=new V5RegionFillLayer();
    private final MapCameraTransition cameraTransition=new MapCameraTransition();
    private final MapAnnotationMotion annotationMotion=new MapAnnotationMotion();
    private double annotationLift;
    private record TextLabel(String text,int x,int y,int color,int priority,int anchorX,int anchorY,boolean spatial){
        TextLabel(String text,int x,int y,int color,int priority){this(text,x,y,color,priority,x,y,false);}
        TextLabel moved(int x,int y){return new TextLabel(text,x,y,color,priority,anchorX,anchorY,spatial);}
    }
    private final List<TextLabel> pendingLabels=new ArrayList<>(144);
    private String structureStatus="";
    private NamedRegionStore.Snapshot outlineSnapshot;
    private double outlineScale=-1;
    private final Map<UUID,List<RegionPolygon.Point>> simplifiedOutlines=new HashMap<>();
    private boolean selectingRegion;
    private RegionDraft regionDraft;
    private boolean editRegionBoundary;
    private int selectedRegionVertex=-1,dragRegionVertex=-1;
    private RegionPolygon.Point dragRegionPreview;
    private NamedRegion redrawOriginal;
    private String redrawName,redrawDescription,regionDraftError;
    private Integer redrawColor;
    private V4RegionEditor redrawReturn;
    V4MapScreen(V4MapSession session,double x,double z){
        super(Component.literal("Cartograph V4"));this.session=session;
        cursorProbe=new MapCursorProbe(session.io.presentationChanges(session.dimension),key->session.io.cursorPage(session.dimension,key));layerPanel=new V4LayerPanel(session.layers,()->session.markers.snapshot);displayPanel=new V4DisplayPanel(session.display,()->minecraft.setScreen(new V5QualityScreen(this,session)));
        var player=net.minecraft.client.Minecraft.getInstance().player;
        camera=session.camera==null?new MapCamera(x,player==null?64:player.getY(),z,1,0,90):session.camera;
        session.camera=camera;
    }
    @Override protected void init(){font=V5Fonts.ui();lastCamera=null;if(frameTiming!=null)frameTiming.reset();slowOverlayReports=0;cancelPointerGestures();cameraTransition.cancel();contextMenu.close();toolMenuOpen=false;hud=null;}
    @Override public boolean isPauseScreen(){return false;}
    private void cancelPointerGestures(){
        gesture.cancel();orbit.cancel();contextMenu.release();viewPanel.release();layerPanel.release();displayPanel.release();
        dragRegionVertex=-1;dragRegionPreview=null;setDragging(false);
    }
    @Override public void tick(){
        super.tick();
        if(!minecraft.isWindowActive())cancelPointerGestures();
    }
    private MapHudLayout hud(){
        var ui=ui();
        if(hud==null||hudWidth!=width||hudHeight!=height||hudDiagnostics!=diagnostics||hudScale!=ui.scale()){hud=MapHudLayout.floating(ui,diagnostics,toolMenuOpen);hudWidth=width;hudHeight=height;hudDiagnostics=diagnostics;hudScale=ui.scale();}
        return hud;
    }
    private static double clamp(double v){return Math.max(-29_999_999,Math.min(29_999_999,v));}
    private double minScale(){
        double minY=minecraft.level==null?-64:minecraft.level.getMinBuildHeight(),maxY=minecraft.level==null?320:minecraft.level.getMaxBuildHeight();
        return Math.max(3.0/1024,zoomLimit.get(camera,Math.max(1,width),Math.max(1,height),minY,maxY,camera.elevationDegrees()==90?384:64));
    }
    private void setCamera(MapCamera c){
        cameraTransition.cancel();applyCamera(c);
    }
    private void applyCamera(MapCamera c){
        camera=new MapCamera(clamp(c.x()),c.y(),clamp(c.z()),c.pixelsPerBlock(),c.yawDegrees(),c.elevationDegrees());
        session.camera=camera;
    }
    private void updatePlan(){
        double scale=Math.max(minScale(),Math.min(16,camera.pixelsPerBlock()));
        if(scale!=camera.pixelsPerBlock())applyCamera(new MapCamera(camera.x(),camera.y(),camera.z(),scale,camera.yawDegrees(),camera.elevationDegrees()));
        int modelPixels=qualityBenchmark!=null&&qualityBenchmark.running()?qualityBenchmark.modelPixels():session.display.quality().modelPixelsSelected();
        if(plan==null||!camera.equals(lastCamera)||width!=lastWidth||height!=lastHeight||plannedModelPixels!=modelPixels){
            plannedModelPixels=modelPixels;
            projection=new MapProjection(camera);
            double minY=minecraft.level==null?-64:minecraft.level.getMinBuildHeight(),maxY=minecraft.level==null?320:minecraft.level.getMaxBuildHeight();
            plan=projection.plan(width,height,minY,maxY,camera.elevationDegrees()==90?384:64,modelPixels).reuse(plan);
            CartographV4Dev.mapViewport(session.dimension,ArchiveFocus.fromView(camera.x(),camera.z(),plan.keys()));
            lastCamera=camera;lastWidth=width;lastHeight=height;
        }
    }
    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        graphics.fill(0,0,width,height,0xff242b30);
        if(minecraft.level==null||!session.dimension.equals(minecraft.level.dimension().location().toString())||
            session.io!=CartographV4Dev.localPresentation(minecraft.getSingleplayerServer())){
            if(frameTiming!=null)frameTiming.reset();return;
        }
        renderMap(graphics,mouseX,mouseY,partialTick);
    }
    @Override public void removed(){cancelPointerGestures();cursorProbe.clear();hoverDetail=null;if(frameTiming!=null)frameTiming.reset();super.removed();}
    private MapCamera benchmarkView(MapCamera base,double scale,double yaw,double elevation,double minY,double maxY){
        var view=new MapCamera(base.x(),base.y(),base.z(),scale,yaw,elevation);
        double minimum=Math.max(3.0/1024,new MapProjection(view).minimumScale(width,height,minY,maxY,elevation==90?384:64));
        return new MapCamera(view.x(),view.y(),view.z(),Math.max(minimum,Math.min(16,scale)),yaw,elevation);
    }
    MapQualityBenchmark startQualityBenchmark(MapRenderQuality quality){
        endQualityBenchmark();updatePlan();cameraTransition.cancel();
        double minY=minecraft.level==null?-64:minecraft.level.getMinBuildHeight(),maxY=minecraft.level==null?320:minecraft.level.getMaxBuildHeight();
        benchmarkOriginal=camera;
        double near=Math.min(16,Math.max(2,camera.pixelsPerBlock()*2));
        if(camera.elevationDegrees()==90&&near==camera.pixelsPerBlock())near=8;
        double far=Math.max(3.0/1024,Math.min(.5,camera.pixelsPerBlock()*.5));
        benchmarkViews=List.of(camera,benchmarkView(camera,near,camera.yawDegrees(),90,minY,maxY),
            benchmarkView(camera,far,camera.yawDegrees()+30,45,minY,maxY));
        int[][] lods=new int[benchmarkViews.size()][];
        for(int i=0;i<lods.length;i++){
            var view=benchmarkViews.get(i);var p=new MapProjection(view);
            int budget=view.elevationDegrees()==90?384:64;
            lods[i]=Arrays.stream(MapRenderQuality.Preset.values())
                .mapToInt(preset->p.plan(width,height,minY,maxY,budget,quality.modelPixels(preset)).lod()).toArray();
        }
        qualityBenchmark=new MapQualityBenchmark(quality,lods,System.nanoTime());
        benchmarkWidth=width;benchmarkHeight=height;
        benchmarkStage=-1;benchmarkExact=benchmarkFallback=-1;
        return qualityBenchmark;
    }
    private void restoreBenchmarkCamera(){
        if(benchmarkOriginal!=null){setCamera(benchmarkOriginal);benchmarkOriginal=null;}
        benchmarkCamera=null;benchmarkViews=List.of();benchmarkStage=-1;
    }
    void endQualityBenchmark(){
        if(qualityBenchmark!=null)qualityBenchmark.abort("cancelled");
        restoreBenchmarkCamera();qualityBenchmark=null;
    }
    private void prepareBenchmarkView(){
        if(qualityBenchmark==null||!qualityBenchmark.running()){restoreBenchmarkCamera();return;}
        var b=qualityBenchmark;
        b.checkTime(System.nanoTime());
        if(width!=benchmarkWidth||height!=benchmarkHeight)b.abort("changed");
        if(benchmarkCamera!=null&&!camera.equals(benchmarkCamera))b.abort("changed");
        if(!b.running()){restoreBenchmarkCamera();return;}
        if(benchmarkStage!=b.stage()){
            benchmarkStage=b.stage();benchmarkExact=benchmarkFallback=-1;
            benchmarkCamera=benchmarkViews.get(b.scene());
            // Temporary view: do not persist the benchmark camera as a user preference.
            camera=benchmarkCamera;
        }
    }
    private void renderMap(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        long frameStarted=frameTiming==null?0:System.nanoTime();
        if(cameraTransition.active()){
            if(session.display.cameraAnimations())applyCamera(cameraTransition.sample(System.nanoTime()));
            else setCamera(cameraTransition.destination(camera));
        }
        prepareBenchmarkView();
        updatePlan();
        var benchmark=qualityBenchmark;
        if(benchmark!=null&&benchmark.running()){
            benchmark.checkTime(System.nanoTime());
            if(!camera.equals(benchmarkCamera)||width!=benchmarkWidth||height!=benchmarkHeight||plan.lod()!=benchmark.lod())benchmark.abort("changed");
        }
        boolean testing=benchmark!=null&&benchmark.running();
        if(testing&&benchmark.measuring())org.lwjgl.opengl.GL11.glFinish();
        long benchmarkStarted=testing?System.nanoTime():0;
        long mapStarted=System.nanoTime();session.prepare(plan.keys());
        long prepared=frameTiming==null?0:System.nanoTime();
        session.resolution.draw(graphics,testing?benchmark.percent():session.display.quality().percent(plan.lod()),()->session.draw(graphics,plan.keys(),camera,projection,width,height,hud()));
        long drawn=System.nanoTime();
        session.recordWork(drawn-mapStarted);
        annotationLift=annotationMotion.update(session.display.annotationMode(),camera.elevationDegrees(),session.display.annotationAnimations(),selectingRegion,System.nanoTime());
        drawRegionFill(graphics);
        labelLayout.begin(hud());pendingLabels.clear();
        // These passes only enqueue GUI rectangles and atlas icons. Preserve
        // rectangle order (including overlapping regions), then submit icons.
        graphics.drawManaged(()->drawMapSymbols(graphics,mouseX,mouseY,partialTick));
        session.icons.flush(graphics);
        long symbolsDone=frameTiming==null?0:System.nanoTime();
        drawMapLabels(graphics);
        session.drawContourLabels(graphics,camera,projection,width,height,hud(),labelLayout);
        if(testing){
            graphics.flush();
            if(benchmark.measuring())org.lwjgl.opengl.GL11.glFinish();
            long now=System.nanoTime();
            int exact=session.exactPages(),fallback=session.fallbackPages();
            boolean ready=exact+fallback>0&&exact==benchmarkExact&&fallback==benchmarkFallback;
            benchmarkExact=exact;benchmarkFallback=fallback;
            benchmark.frame(now-benchmarkStarted,ready,session.resolution.applied(),now);
        }
        long labelsDone=frameTiming==null?0:System.nanoTime();
        var ui=ui();int mx=(int)Math.floor(ui.logical(mouseX)),my=(int)Math.floor(ui.logical(mouseY));
        graphics.flush();graphics.pose().pushPose();
        try{
            graphics.pose().scale((float)ui.scale(),(float)ui.scale(),1);
            updateHover(mouseX,mouseY,mx,my,ui);
            drawHud(graphics,mx,my,ui.width(),ui.height());
            if(selectingRegion)drawDraftControls(graphics,mx,my);
            // Finish the HUD's deferred text before drawing opaque modal/popover backgrounds.
            session.icons.flush(graphics);graphics.flush();
            graphics.pose().translate(0,0,100);
            layerPanel.render(graphics,font,ui.width(),ui.height(),mx,my);
            viewPanel.render(graphics,font,ui.width(),ui.height(),mx,my,session.style,camera,selectingRegion);
            displayPanel.render(graphics,font,ui.width(),ui.height(),mx,my,ui.scale());
            graphics.flush();graphics.pose().translate(0,0,100);
            contextMenu.render(graphics,font,ui.width(),ui.height(),mx,my,session.icons);
            session.icons.flush(graphics);graphics.flush();
        }finally{graphics.pose().popPose();}
        if(frameTiming!=null){
            long finished=System.nanoTime();
            if(finished-drawn>50_000_000L&&slowOverlayReports<8){
                slowOverlayReports++;
                TIMING_LOG.info("V4 slow overlay (ns): symbols={} labels={} hud={} markers={} labelsVisible={}",
                    symbolsDone-drawn,labelsDone-symbolsDone,finished-labelsDone,drawnMarkers.size(),visibleLabels.size());
                TIMING_LOG.info("V4 slow overlay HUD detail (ns): textAndPanels={} controls={} icons={} tooltip={}",
                    hudTextNanos,hudControlsNanos,hudIconsNanos,hudTooltipNanos);
            }
            var stats=frameTiming.frame(frameStarted,mapStarted,prepared,drawn,finished);
            if(stats!=null){
                TIMING_LOG.info("V4 map frame timing (ns): {}",stats);
                TIMING_LOG.info("V4 map coverage LOD {}: {} | {}",plan.lod(),session.coverageStatus(plan.keys()),session.pages.metrics());
            }
        }
    }
    private void drawMapSymbols(GuiGraphics graphics,int mouseX,int mouseY,float partialTick){
        drawRegions(graphics,mouseX,mouseY);
        if(minecraft!=null&&minecraft.player!=null){
            var player=minecraft.player;
            var position=player.getPosition(partialTick);
            var p=projection.project(position.x,position.y,position.z);
            double px=width/2.0+p.x(),py=height/2.0+p.y();
            if(px>=0&&px<width&&py>=0&&py<height){
                var heading=PlayerHeading.direction(camera,player.getViewYRot(partialTick));
                int x=(int)Math.round(px),y=(int)Math.round(py);
                if(plan.lod()>=7){
                    int radius=PlayerHeading.OVERVIEW_RADIUS;
                    if(labelLayout.reserve(x,y,radius,radius)){
                        // Hollow location brackets leave the actual observed cells visible.
                        int color=0xffffd566;
                        for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                            int a=x+sx*radius,b=y+sy*radius;
                            graphics.fill(Math.min(a,a-sx*3),b,Math.max(a,a-sx*3)+1,b+1,color);
                            graphics.fill(a,Math.min(b,b-sy*3),a+1,Math.max(b,b-sy*3)+1,color);
                        }
                        double ax=px+heading.x()*PlayerHeading.OVERVIEW_ARROW_OFFSET,ay=py+heading.y()*PlayerHeading.OVERVIEW_ARROW_OFFSET;
                        int ar=PlayerHeading.OVERVIEW_ARROW_RESERVE;
                        if(labelLayout.reserve((int)Math.round(ax),(int)Math.round(ay),ar,ar))
                            session.icons.player(ax,ay,heading,PlayerHeading.OVERVIEW_ARROW_SIZE);
                    }
                }else if(labelLayout.reserve(x,y,PlayerHeading.RESERVE,PlayerHeading.RESERVE))session.icons.player(px,py,heading);
            }
        }
        session.beginSymbolVisibility(camera);
        drawMarkers(graphics);
        drawStructures(graphics);
    }
    private static String tr(String key,Object... args){return Component.translatable("cartograph_v4.hud."+key,args).getString();}
    private void setToolMenu(boolean open){toolMenuOpen=open;hud=null;gesture.cancel();orbit.cancel();}
    private void activate(Action action){
        gesture.cancel();orbit.cancel();contextMenu.close();
        switch(action){
            case LAYERS->{viewPanel.close();displayPanel.close();layerPanel.toggle(hud());}
            case VIEW->{layerPanel.close();displayPanel.close();viewPanel.toggle(hud());}
            case SETTINGS->{layerPanel.close();viewPanel.close();displayPanel.toggle(hud());}
            case MARKERS->{if(!selectingRegion)minecraft.setScreen(new V4MarkerManager(this,session));}
            case TELEPORT->{if(!selectingRegion&&minecraft.player!=null)openTeleport(this,(int)Math.floor(camera.x()),(int)Math.floor(minecraft.player.getY()),(int)Math.floor(camera.z()),MapTeleport.Mode.SURFACE);}
            case REGIONS->{if(!selectingRegion)minecraft.setScreen(new V4RegionManager(this,session.regions));}
            case DIAGNOSTICS->diagnostics=!diagnostics;
            case ZOOM_IN->zoomCenter(1.25);
            case ZOOM_OUT->zoomCenter(.8);
            case CENTER->centerPlayer();
            case NORTH->rotateAtCenter(0,90);
            case CLOSE->{if(selectingRegion)cancelRegionDraft();else onClose();}
        }
        if(toolMenuOpen)setToolMenu(false);
    }
    private void applyView(Choice choice){
        var next=MapViewOptions.apply(new MapViewOptions.Selection(session.style,cameraTransition.destination(camera)),choice,selectingRegion);
        session.style=next.style();
        if(choice.style()==null&&!cameraTransition.destination(camera).equals(next.camera())){orbit.cancel();rotateAtCenter(next.camera().yawDegrees(),next.camera().elevationDegrees());}
    }
    private MapCamera.World centerPivot(){
        var hit=session.pick(camera,0,0);
        return hit==null?new MapCamera.World(camera.x(),camera.y(),camera.z()):hit.world();
    }
    private void rotateAtCenter(double yaw,double elevation){
        if(selectingRegion&&elevation!=90)return;
        applyCamera(cameraTransition.begin(camera,yaw,elevation,centerPivot(),System.nanoTime(),session.display.cameraAnimations()&&!selectingRegion));
    }
    private void centerPlayer(){
        if(minecraft!=null&&minecraft.player!=null)setCamera(new MapCamera(minecraft.player.getX(),minecraft.player.getY(),minecraft.player.getZ(),camera.pixelsPerBlock(),camera.yawDegrees(),camera.elevationDegrees()));
    }
    private void zoomCenter(double factor){
        setCamera(camera.zoomAt(Math.max(minScale(),Math.min(16,camera.pixelsPerBlock()*factor)),new MapCamera.World(camera.x(),camera.y(),camera.z())));
    }
    private static void panel(GuiGraphics g,MapHudLayout.Rect r,int color){if(r.w()>0&&r.h()>0)g.fill(r.x(),r.y(),r.x()+r.w(),r.y()+r.h(),color);}
    private List<RegionDraftControls.Button> draftControls(){
        var u=ui();return selectingRegion?RegionDraftControls.layout(u.width(),u.height(),hud(),true):List.of();
    }
    private boolean draftBlocks(double x,double y){return RegionDraftControls.at(draftControls(),x,y)!=null;}
    private void drawDraftControls(GuiGraphics g,int mx,int my){
        for(var button:draftControls()){
            var r=button.bounds();boolean enabled=switch(button.action()){
                case UNDO->regionDraft.canUndo();case REMOVE->selectedRegionVertex>=0;case FINISH->regionDraft.size()>=3;case CANCEL->true;
            };
            V5MapChrome.button(g,r,enabled,r.contains(mx,my));
            String label=font.plainSubstrByWidth(tr("draft_"+button.action().name().toLowerCase(Locale.ROOT)),Math.max(1,r.w()-6));
            g.drawString(font,label,r.x()+(r.w()-font.width(label))/2,r.y()+7,V5MapChrome.color(enabled?MapUiPalette.Role.TEXT:MapUiPalette.Role.DISABLED),false);
        }
    }
    private boolean panelAt(double x,double y,MapDisplaySettings.Ui ui){
        return displayPanel.contains(x,y,ui.width(),ui.height())||viewPanel.contains(x,y,ui.width(),ui.height())||layerPanel.contains(x,y,ui.width(),ui.height());
    }
    private void updateHover(int mx,int my,int ux,int uy,MapDisplaySettings.Ui ui){
        if(mx<0||my<0||mx>=width||my>=height||hud().blocks(ux,uy)||panelAt(ux,uy,ui)||draftBlocks(ux,uy)||contextMenu.isOpen()){
            hoverHit=null;hoverDetail=null;hoverCamera=null;hoverSampleTime=0;hoverX=-1;hoverY=-1;cursorProbe.clear();return;
        }
        long now=System.nanoTime();
        boolean same=camera.equals(hoverCamera)&&hoverX==mx&&hoverY==my;
        if(!same){hoverHit=null;hoverDetail=null;}
        if(now-hoverSampleTime>=100_000_000L){
            hoverSampleTime=now;hoverCamera=camera;hoverX=mx;hoverY=my;
            hoverHit=session.pick(camera,mx-width/2.0,my-height/2.0);
            same=true;
        }
        // Flat map: X/Z are exact geometry even before the next ray sample.
        // Optional L0 read only after stationary hover; never requests world generation.
        if(camera.elevationDegrees()==90){
            var w=camera.atHeight(mx-width/2.0,my-height/2.0,camera.y());
            if(same&&hoverHit!=null&&hoverHit.lod()!=0)
                hoverDetail=cursorProbe.update((int)Math.floor(w.x()),(int)Math.floor(w.z()),now);
            else if(hoverHit==null||hoverHit.lod()==0){cursorProbe.clear();hoverDetail=null;}
        }else{cursorProbe.clear();hoverDetail=null;}
        if(!same){hoverX=mx;hoverY=my;hoverCamera=camera;}
    }
    private String hoverCoordinates(){
        if(hoverDetail!=null){
            var w=camera.atHeight(hoverX-width/2.0,hoverY-height/2.0,camera.y());
            return tr("cursor_coords",(int)Math.floor(w.x()),Integer.toString(hoverDetail.height()),(int)Math.floor(w.z()),1);
        }
        if(hoverHit==null){
            if(hoverX>=0&&hoverY>=0&&camera.equals(hoverCamera)&&camera.elevationDegrees()==90){
                var w=camera.atHeight(hoverX-width/2.0,hoverY-height/2.0,camera.y());
                return tr("cursor_coords_unknown",(int)Math.floor(w.x()),(int)Math.floor(w.z()));
            }
            return hoverX<0?tr("cursor_idle"):tr("cursor_unavailable");
        }
        var hit=hoverHit;var w=hit.world();
        String y=Float.isFinite(hit.surfaceY())?Integer.toString((int)Math.floor(hit.surfaceY())):tr("unknown");
        if(hit.lod()!=0||!hit.completeSurface()||hit.side())y="~"+y;
        return tr("cursor_coords",(int)Math.floor(w.x()),y,(int)Math.floor(w.z()),1<<hit.lod());
    }
    private String hoverBiome(){
        String key=hoverDetail!=null?hoverDetail.biome():hoverHit==null?null:hoverHit.biomeKey();
        if(key==null||key.isBlank())return "";
        var id=net.minecraft.resources.ResourceLocation.tryParse(key);
        String label=id==null?key:Component.translatableWithFallback("biome."+id.getNamespace()+"."+id.getPath().replace('/','.'),key).getString();
        return label;
    }
    private void drawHud(GuiGraphics g,int mx,int my,int width,int height){
        long hudStarted=frameTiming==null?0:System.nanoTime();
        var layout=hud();var d=layout.debug();
        String style=tr("style."+session.style.name().toLowerCase(Locale.ROOT));
        String status=selectingRegion?(regionDraftError==null?tr(editRegionBoundary?"polygon_edit":"polygon_draft",regionDraft.size()):regionDraftError):
            session.markers.error!=null?session.markers.error:session.regions.error!=null?session.regions.error:
            session.markers.busy()||session.regions.busy()?tr("loading"):plan.lod()>=7?tr("overview_hint"):"";
        var chrome=V5MapChrome.colors(V4UiTheme.current());
        g.drawManaged(()->{
            V5MapChrome.surface(g,layout.header(),chrome);
            V5MapChrome.surface(g,layout.status(),chrome);
            for(var dock:layout.docks())V5MapChrome.surface(g,dock.bounds(),chrome);
            if(d.w()>0)panel(g,d,0xf3212e37);
            for(var c:layout.controls()){
                var r=c.bounds();
                if(c.action()==Action.CLOSE||c.action()==Action.CENTER||c.action()==Action.VIEW)
                    V5MapChrome.surface(g,r,chrome);
                if(r.contains(mx,my))V5MapChrome.inset(g,r,chrome.soft());
            }
            if(layout.header().contains(mx,my)||toolMenuOpen)V5MapChrome.inset(g,layout.header(),chrome.soft());
        });
        var brand=layout.header();var readout=layout.status();
        if(brand.w()>=35&&brand.h()>=20){
            V5MapChrome.text(g,font,tr("world_map"),brand.x()+26,brand.y()+(brand.h()-8)/2,brand.w()-41,chrome.ink());
            V5MapChrome.text(g,font,toolMenuOpen?"▴":"▾",brand.x()+brand.w()-12,brand.y()+brand.h()/2-4,10,chrome.accent());
        }
        if(readout.w()>=30&&readout.h()>=22){
            int x=readout.x()+6,y=readout.y()+5,w=readout.w()-12;
            V5MapChrome.text(g,font,hoverCoordinates(),x,y,w,chrome.ink());
            if(readout.h()>=31){String biome=hoverBiome();V5MapChrome.text(g,font,biome.isEmpty()?style:biome+" | "+style,x,y+12,w,chrome.muted());}
            if(readout.h()>=40)V5MapChrome.text(g,font,status.isEmpty()?tr("precision",1<<plan.lod()):status,x,y+24,w,chrome.accent());
        }
        if(d.w()>0){
            String[] lines={"LOD "+plan.lod()+" | pages "+session.exactPages()+"+"+session.fallbackPages()+"/"+plan.keys().size(),
                "Draw "+session.drawCalls()+" | quads "+session.quads(),
                "Tex "+session.uploads()+" | mesh "+session.meshUploads()+" | "+session.pressureStatus(),
                session.contourStatus()+" | "+session.shoreStatus(),structureStatus,
                picked==null?"Pick —":"Pick "+(int)Math.floor(picked.world().x())+" "+(int)Math.floor(picked.world().y())+" "+(int)Math.floor(picked.world().z())+" | LOD "+picked.lod()};
            for(int i=0;i<lines.length&&i*11+14<=d.h();i++)g.drawString(font,font.plainSubstrByWidth(lines[i],Math.max(1,d.w()-12)),d.x()+6,d.y()+5+i*11,0xffc3d4df);
        }
        long hudTextDone=frameTiming==null?0:System.nanoTime();
        for(var c:layout.controls()){
            var r=c.bounds();int icon=Math.max(6,Math.min(18,r.h()-5));
            String label=c.action()==Action.VIEW?(int)camera.yawDegrees()+"° / "+(int)camera.elevationDegrees()+"°":tr(c.action()==Action.CLOSE?"exit_map":c.action()==Action.CENTER?"locate":c.action().name().toLowerCase(Locale.ROOT));
            boolean iconOnly=c.action()==Action.CLOSE||c.action()==Action.CENTER;
            if(!iconOnly&&r.w()>=34)V5MapChrome.text(g,font,label,r.x()+22,r.y()+(r.h()-8)/2,r.w()-25,chrome.ink());
            session.icons.draw(c.action()==Action.VIEW?MapIcons.Icon.NORTH:MapIcons.toolbar(c.action()),r.x()+(iconOnly?r.w()/2:Math.min(12,r.w()/2)),r.y()+r.h()/2,icon,chrome.accent());
        }
        long hudControlsDone=frameTiming==null?0:System.nanoTime();
        if(brand.w()>=35&&brand.h()>=20)session.icons.draw(MapIcons.Icon.LAYERS,brand.x()+13,brand.y()+brand.h()/2,20,chrome.accent());
        session.icons.flush(g);
        if(!contextMenu.isOpen()&&!panelAt(mx,my,ui())){
            Action hovered=layout.actionAt(mx,my);
            String tip=hovered==Action.CLOSE?tr("exit_map"):hovered==Action.CENTER?tr("locate"):null;
            if(tip!=null){
                int tw=Math.min(width-4,font.width(tip)+10),tx=Math.max(2,Math.min(width-tw-2,mx-tw/2)),ty=my+16<height?my+10:my-17;
                V5MapChrome.surface(g,new MapHudLayout.Rect(tx,ty,tw,15),chrome);
                V5MapChrome.text(g,font,tip,tx+5,ty+3,tw-10,chrome.ink());
            }
        }
        if(frameTiming!=null){
            long done=System.nanoTime();
            hudTextNanos=hudTextDone-hudStarted;hudControlsNanos=hudControlsDone-hudTextDone;
            hudIconsNanos=done-hudControlsDone;hudTooltipNanos=0;
        }
    }
    void centerOn(Marker m){setCamera(new MapCamera(m.x(),m.y(),m.z(),camera.pixelsPerBlock(),camera.yawDegrees(),camera.elevationDegrees()));}
    private void drawMarkers(GuiGraphics g){
        drawnMarkers.clear();
        var snapshot=session.markers.snapshot;
        if(!session.layers.visible(Layer.MARKERS)||snapshot==null)return;
        int size=session.display.markerSize(camera.pixelsPerBlock()),radius=session.display.markerRadius(camera.pixelsPerBlock());
        for(Marker m:snapshot.active()){
            if(!session.layers.markerVisible(m))continue;
            var p=projection.project(m.x()+.5,m.y()+1,m.z()+.5);
            int x=(int)Math.round(width/2.0+p.x()),anchorY=(int)Math.round(height/2.0+p.y());
            int lift=MapAnnotationMotion.lift(annotationLift,radius+12),y=anchorY-lift;
            if(drawnMarkers.size()>=128)break;
            if(!labelLayout.reserve(x,y,radius,radius))continue;
            drawnMarkers.add(new DrawnMarker(m,x,y,radius));
            var state=session.symbolAnchorState(camera,m.x()+.5,m.y()+1,m.z()+.5);
            boolean hidden=state==MapSymbolVisibility.State.OCCLUDED;
            drawAnnotationIcon(g,MapIcons.marker(m.icon()),x,y,anchorY,size,radius,m.color(),hidden);
            if(drawnMarkers.size()<=48)pendingLabels.add(new TextLabel(m.name(),x,y+radius+4,MapAnnotationStyle.labelInk(session.style,m.color(),false,hidden),0,x,anchorY,true));
        }
    }
    private void drawStructures(GuiGraphics g){
        if(!session.layers.structuresActive()){structureStatus=tr("structures_off");return;}
        boolean raised=camera.elevationDegrees()!=90;
        double minY=raised&&minecraft.level!=null?minecraft.level.getMinBuildHeight():camera.y();
        double maxY=raised&&minecraft.level!=null?minecraft.level.getMaxBuildHeight():camera.y();
        var bounds=StructureView.bounds(projection.bounds(width,height,minY,maxY));
        var result=session.structureView.tick(bounds,session.io.structureRevision(session.dimension),session.layers.categoryMask());
        structureStatus=result.limited()?tr("structures_limited"):session.structureView.error()!=null?tr("structures_error"):session.structureView.busy()?tr("structures_loading"):tr("structures_count",result.starts().size());
        int displayed=0,size=session.display.structureSize(camera.pixelsPerBlock()),radius=MapDisplaySettings.symbolRadius(size);
        for(var start:result.starts()){
            double yAnchor=camera.y();
            boolean approximate=!start.exactCenter();
            if(raised){
                var heightSample=session.structureHeight(plan.lod(),start.x(),start.z());
                if(heightSample==null)continue; // No observed, currently rendered surface: no fabricated altitude.
                yAnchor=heightSample.y();
                approximate|=!heightSample.exact();
            }
            var projected=projection.project(start.x()+.5,yAnchor,start.z()+.5);
            int x=(int)Math.round(width/2.0+projected.x());
            int anchorY=(int)Math.round(height/2.0+projected.y()),y=anchorY-MapAnnotationMotion.lift(annotationLift,radius+12);
            if(displayed>=96)break;
            if(!labelLayout.reserve(x,y,radius,radius))continue;
            displayed++;
            var description=StructureCatalog.describe(start.type());
            var state=session.symbolAnchorState(camera,start.x()+.5,yAnchor,start.z()+.5);
            boolean hidden=state==MapSymbolVisibility.State.OCCLUDED;
            drawAnnotationIcon(g,MapIcons.structure(description.category()),x,y,anchorY,size,radius,0x9cdaef,hidden);
            if(displayed<=32){
                String name=Component.translatableWithFallback(description.translationKey(),description.fallback()).getString();
                // Approximate structure centers remain tracked in source metadata, not in place names.
                pendingLabels.add(new TextLabel(name,x,y+radius+4,MapAnnotationStyle.labelInk(session.style,0x9cdaef,false,hidden),1,x,anchorY,true));
            }
        }
    }
    /** Same icon and lift policy for observed structures and authored markers. */
    private void drawAnnotationIcon(GuiGraphics g,MapIcons.Icon icon,int x,int y,int anchorY,int size,int radius,int rgb,boolean hidden){
        if(anchorY>y){
            int ink=MapAnnotationStyle.iconInk(session.style,rgb,hidden);
            drawAnnotationTether(g,x,anchorY,x,y+radius,MapAnnotationMotion.alpha(ink,MapAnnotationMotion.lift(annotationLift,hidden?85:170)));
            int alpha=MapAnnotationMotion.lift(annotationLift,100);
            g.fill(x-1,anchorY-1,x+2,anchorY+2,MapAnnotationMotion.alpha(ink,alpha));
        }
        session.icons.annotation(icon,x,y,size,MapAnnotationStyle.iconInk(session.style,rgb,hidden),
            MapAnnotationStyle.halo(session.style,hidden),MapAnnotationStyle.hand(session.style));
    }
    private record VisibleLabel(TextLabel label,String name,int halfW,int halfH,int centerY){}
    private final List<VisibleLabel> visibleLabels=new ArrayList<>(144);
    private VisibleLabel placeLabel(TextLabel label,String name,int halfW,int halfH){
        // Region names are important geographic context. If a player/marker/structure
        // already occupies the exact anchor, try nearby screen-space positions instead
        // of silently dropping the region name. Keep ordinary labels at their authored
        // position and preserve the existing priority order.
        int[][] offsets=label.priority()==2?new int[][]{
            {0,-14},{0,14},{-22,0},{22,0},{-22,-14},{22,-14},{-22,14},{22,14},
            {0,-28},{0,28},{-40,0},{40,0}
        }:new int[][]{{0,0}};
        for(var offset:offsets){
            int x=label.x()+offset[0],y=label.y()+offset[1],centerY=y+halfH;
            if(!labelLayout.reserve(x,centerY,halfW,halfH))continue;
            var placed=offset[0]==0&&offset[1]==0?label:label.moved(x,y);
            return new VisibleLabel(placed,name,halfW,halfH,centerY);
        }
        return null;
    }
    private void drawMapLabels(GuiGraphics g){
        visibleLabels.clear();
        pendingLabels.sort(Comparator.comparingInt(TextLabel::priority));
        double scale=session.display.mapLabelScale(minecraft.getWindow().getGuiScale());
        for(var label:pendingLabels){
            String name=font.plainSubstrByWidth(label.text(),120);
            int halfW=(int)Math.ceil(font.width(name)*scale/2)+3,halfH=(int)Math.ceil(font.lineHeight*scale/2)+1;
            if(name.isEmpty())continue;
            var placed=placeLabel(label,name,halfW,halfH);
            if(placed!=null)visibleLabels.add(placed);
        }
        if(visibleLabels.isEmpty())return;
        boolean hand=MapAnnotationStyle.hand(session.style);
        g.drawManaged(()->{
            for(var v:visibleLabels){
                var label=v.label;
                if(label.priority()==2&&label.spatial()&&annotationLift>0)
                    drawAnnotationTether(g,label.anchorX(),label.anchorY(),label.x(),v.centerY,MapAnnotationMotion.alpha(label.color(),MapAnnotationMotion.lift(annotationLift,170)));
                var text=Component.literal(v.name);
                boolean hidden=(label.color()>>>24)<200;
                int background=hand?(hidden?0x70f4ead1:0xb8f4ead1):(hidden?0x7015202b:0xc415202b);
                int ink=hand?0xff30271d:0xfff7fbff;
                if(hidden)ink=(ink&0xffffff)|0xb0000000;
                // One text pass on a compact contrast surface; no displaced glyph copies.
                int left=label.x()-v.halfW,top=v.centerY-v.halfH,right=label.x()+v.halfW+1,bottom=v.centerY+v.halfH+1;
                // Soft corners without overlapping translucent fill primitives.
                g.fill(left+1,top,right-1,bottom,background);
                g.fill(left,top+1,left+1,bottom-1,background);
                g.fill(right-1,top+1,right,bottom-1,background);
                g.pose().pushPose();
                try{
                    double physical=minecraft.getWindow().getGuiScale();
                    double tx=Math.round(label.x()*physical)/physical;
                    double ty=Math.round((label.y()+1)*physical)/physical;
                    g.pose().translate(tx,ty,0);g.pose().scale((float)scale,(float)scale,1);
                    g.drawString(font,text,-font.width(text)/2,0,ink,false);
                }finally{g.pose().popPose();}
            }
        });
    }
    void beginRegion(){
        clearRegionDraft();selectingRegion=true;regionDraft=new RegionDraft();setToolMenu(false);
        layerPanel.close();viewPanel.close();displayPanel.close();contextMenu.close();gesture.cancel();orbit.cancel();
        setCamera(camera.withAngles(camera.yawDegrees(),90));
    }
    void redrawRegion(NamedRegion original,String name,String description,int color,V4RegionEditor returnEditor){
        beginRegion();redrawOriginal=original;redrawName=name;redrawDescription=description;redrawColor=color;redrawReturn=returnEditor;
    }
    void editRegionBoundary(NamedRegion original,RegionPolygon polygon,String name,String description,int color,V4RegionEditor returnEditor){
        // Validate before entering draft mode. Legacy rectangles use inclusive block extents.
        var initial=polygon!=null?new RegionDraft(polygon.points()):RegionDraft.fromRegion(original);
        redrawRegion(original,name,description,color,returnEditor);
        regionDraft=initial;editRegionBoundary=true;
        var p=initial.finish();
        setCamera(new MapCamera(p.centerX(),camera.y(),p.centerZ(),
            Math.max(minScale(),Math.min(camera.pixelsPerBlock(),Math.min(width,height)*.65/Math.max(1,Math.max(p.maxX()-(double)p.minX(),p.maxZ()-(double)p.minZ())))),
            camera.yawDegrees(),90));
    }
    private void undoRegionEdit(){regionDraft.undo();selectedRegionVertex=-1;dragRegionVertex=-1;dragRegionPreview=null;regionDraftError=null;}
    private void removeRegionVertex(){
        if(selectedRegionVertex>=0&&regionDraft.remove(selectedRegionVertex)){selectedRegionVertex=-1;regionDraftError=null;}
    }
    private int regionVertexAt(double mx,double my){
        return RegionDraftHit.vertex(regionDraft.points(),camera,mx-width/2.0,my-height/2.0,Math.max(6,ui().scale()*5));
    }
    private void clearRegionDraft(){
        selectingRegion=false;regionDraft=null;editRegionBoundary=false;selectedRegionVertex=-1;dragRegionVertex=-1;dragRegionPreview=null;redrawOriginal=null;redrawName=null;redrawDescription=null;redrawColor=null;redrawReturn=null;regionDraftError=null;
    }
    private void cancelRegionDraft(){
        var back=redrawReturn;clearRegionDraft();
        if(back!=null)minecraft.setScreen(back);
    }
    private void addRegionPoint(int x,int z){
        var result=regionDraft.add(new RegionPolygon.Point(x,z));regionEditResult(result);
        if(result==RegionDraft.Result.ADDED)selectedRegionVertex=regionDraft.size()-1;
    }
    private void regionEditResult(RegionDraft.Result result){
        regionDraftError=switch(result){case ADDED,UNCHANGED->null;case LIMIT->tr("polygon_limit");case DUPLICATE->tr("polygon_duplicate");};
    }
    private void finishRegionDraft(){
        if(session.regions.busy()||session.regions.snapshot==null){regionDraftError=tr("loading");return;}
        try{
            var p=regionDraft.finish();
            var editor=new V4RegionEditor(this,session.regions,redrawOriginal,p.minX(),p.minZ(),p.maxX()-1,p.maxZ()-1,p,redrawName,redrawDescription,redrawColor);
            if(redrawReturn!=null)editor.returnTo(redrawReturn.returnScreen());
            clearRegionDraft();minecraft.setScreen(editor);
        }catch(IllegalArgumentException ex){regionDraftError=tr("polygon_invalid");}
    }
    void centerRegion(NamedRegion r){
        double span=Math.hypot(r.maxX()-(double)r.minX()+1,r.maxZ()-(double)r.minZ()+1);
        double scale=Math.max(minScale(),Math.min(16,Math.min(width,height)*.7/Math.max(1,span)));
        setCamera(new MapCamera((r.minX()+(double)r.maxX()+1)/2,camera.y(),(r.minZ()+(double)r.maxZ()+1)/2,scale,camera.yawDegrees(),90));
    }
    private int[] blockAt(double mx,double my){
        var w=camera.atHeight(mx-width/2.0,my-height/2.0,camera.y());
        return new int[]{(int)Math.floor(clamp(w.x())),(int)Math.floor(clamp(w.z()))};
    }
    private void drawRegionFill(GuiGraphics g){
        if(camera.elevationDegrees()!=90||session.display.annotationMode()==MapAnnotationMotion.Mode.SIMPLE)return;
        var snapshot=session.layers.visible(Layer.REGION_BORDERS)?session.regions.snapshot:null;
        RegionPolygon draft=null;
        if(selectingRegion&&regionDraft.size()>=3){
            try{
                var points=new ArrayList<>(regionDraft.points());
                if(dragRegionVertex>=0&&dragRegionPreview!=null)points.set(dragRegionVertex,dragRegionPreview);
                draft=new RegionPolygon(points);
            }catch(IllegalArgumentException ignored){/* invalid drafts retain editable outline */}
        }
        if(snapshot!=null||draft!=null)regionFill.draw(g,snapshot,camera,projection,width,height,
            selectingRegion&&redrawOriginal!=null?redrawOriginal.id():null,draft,redrawColor==null?0xffcc55:redrawColor,annotationLift,session.style);
    }
    private void drawRegions(GuiGraphics g,int mx,int my){
        boolean raised=camera.elevationDegrees()!=90;
        var snapshot=session.regions.snapshot;
        boolean names=session.layers.visible(Layer.REGIONS),borders=!raised&&session.layers.visible(Layer.REGION_BORDERS);
        if(raised&&names)session.beginRegionLabels(camera);
        if((names||borders)&&snapshot!=null){
            if(borders&&(outlineSnapshot!=snapshot||outlineScale!=camera.pixelsPerBlock())){
                outlineSnapshot=snapshot;outlineScale=camera.pixelsPerBlock();simplifiedOutlines.clear();
            }
            double minY=raised&&minecraft.level!=null?minecraft.level.getMinBuildHeight():camera.y();
            double maxY=raised&&minecraft.level!=null?minecraft.level.getMaxBuildHeight():camera.y();
            var b=projection.bounds(width,height,minY,maxY);
            var visible=snapshot.active().stream().filter(r->r.intersects(b))
                .sorted(Comparator.comparingLong(NamedRegion::area).reversed().thenComparing(NamedRegion::id)).limit(64).toList();
            for(var r:visible){
                if(selectingRegion&&redrawOriginal!=null&&r.id().equals(redrawOriginal.id()))continue;
                if(borders){
                    if(r.polygon()!=null)drawOutline(g,simplifiedOutlines.computeIfAbsent(r.id(),id->RegionOutline.simplify(r.polygon().points(),outlineScale)),true,r.color(),false);
                    else drawRectangleBorder(g,r);
                }
                if(names){
                    if(Math.max(r.maxX()-(double)r.minX()+1,r.maxZ()-(double)r.minZ()+1)*camera.pixelsPerBlock()<18)continue;
                    double ax=r.centerX(),az=r.centerZ(),ay=camera.y();
                    boolean approximate=false;
                    if(raised){
                        // The region is still a horizontal footprint. Label altitude
                        // comes only from a complete, currently rendered surface cell.
                        var sample=session.structureHeight(plan.lod(),(int)Math.floor(ax),(int)Math.floor(az));
                        if(sample==null)continue;
                        ay=sample.y();approximate=!sample.exact();
                    }
                    var p=projection.project(ax,ay,az);
                    double px=width/2.0+p.x(),py=height/2.0+p.y();
                    if(px<0||px>=width||py<0||py>=height)continue;
                    if(raised&&!session.regionAnchorVisible(camera,ax,ay,az))continue;
                    int lift=MapAnnotationMotion.lift(annotationLift,20);
                    pendingLabels.add(new TextLabel(r.name(),(int)px,(int)py-4-lift,MapAnnotationStyle.labelInk(session.style,r.color(),true,false),2,(int)px,(int)py,true));
                }
            }
        }
        if(selectingRegion){
            var points=new ArrayList<>(regionDraft.points());
            if(dragRegionVertex>=0&&dragRegionPreview!=null)points.set(dragRegionVertex,dragRegionPreview);
            int color=redrawColor==null?0xffcc55:redrawColor;
            drawOutline(g,points,editRegionBoundary,color,true);
            if(selectedRegionVertex>=0&&selectedRegionVertex<points.size()){
                var p=points.get(selectedRegionVertex);var v=projection.project(p.x(),camera.y(),p.z());
                int x=(int)Math.round(width/2.0+v.x()),y=(int)Math.round(height/2.0+v.y());
                if(x>=0&&x<width&&y>=0&&y<height)g.renderOutline(x-5,y-5,11,11,0xffFFFFFF);
            }
            var u=ui();
            if(!editRegionBoundary&&dragRegionVertex<0&&!points.isEmpty()&&mx>=0&&mx<width&&my>=0&&my<height&&!hud().blocks(u.logical(mx),u.logical(my))&&!panelAt(u.logical(mx),u.logical(my),u)&&!draftBlocks(u.logical(mx),u.logical(my))){
                var end=blockAt(mx,my);
                drawEdge(g,points.getLast().x(),points.getLast().z(),end[0],end[1],0x99000000|color);
                if(points.size()>=2)drawEdge(g,end[0],end[1],points.getFirst().x(),points.getFirst().z(),0x55000000|color);
            }
        }
    }
    private void drawAnnotationTether(GuiGraphics g,double x0,double y0,double x1,double y1,int color){
        var line=RegionLineClip.clip(x0,y0,x1,y1,width,height);
        if(line==null)return;
        double dx=line.x1()-line.x0(),dy=line.y1()-line.y0();
        if(Math.hypot(dx,dy)<1)return;
        g.pose().pushPose();
        try{g.pose().translate(line.x0(),line.y0(),0);g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(dy,dx)));
            g.fill(0,0,(int)Math.ceil(Math.hypot(dx,dy)),1,color);}
        finally{g.pose().popPose();}
    }
    private void drawRectangleBorder(GuiGraphics g,NamedRegion r){
        double x0=r.minX(),z0=r.minZ(),x1=r.maxX()+1.0,z1=r.maxZ()+1.0;int c=MapAnnotationStyle.regionEdge(session.style,r.color());
        drawRegionEdge(g,x0,z0,x1,z0,c);drawRegionEdge(g,x1,z0,x1,z1,c);
        drawRegionEdge(g,x1,z1,x0,z1,c);drawRegionEdge(g,x0,z1,x0,z0,c);
    }
    private void drawOutline(GuiGraphics g,List<RegionPolygon.Point> points,boolean closed,int color,boolean vertices){
        for(int i=1;i<points.size();i++)drawStyledRegionEdge(g,points.get(i-1),points.get(i),color,vertices);
        if(closed&&points.size()>=3)drawStyledRegionEdge(g,points.getLast(),points.getFirst(),color,vertices);
        if(vertices)for(var p:points){
            var a=projection.project(p.x(),camera.y(),p.z());
            int x=(int)Math.round(width/2.0+a.x()),y=(int)Math.round(height/2.0+a.y());
            if(x>=-4&&x<=width+4&&y>=-4&&y<=height+4)g.fill(x-3,y-3,x+4,y+4,0xff000000|color);
        }
    }
    private void drawStyledRegionEdge(GuiGraphics g,RegionPolygon.Point a,RegionPolygon.Point b,int color,boolean editing){
        if(editing)drawEdge(g,a.x(),a.z(),b.x(),b.z(),0xe0000000|color);
        else drawRegionEdge(g,a.x(),a.z(),b.x(),b.z(),MapAnnotationStyle.regionEdge(session.style,color));
    }
    private void drawRegionEdge(GuiGraphics g,double x0,double z0,double x1,double z1,int color){
        if(!MapAnnotationStyle.hand(session.style)){drawEdge(g,x0,z0,x1,z1,color,1);return;}
        double dx=x1-x0,dz=z1-z0,len=Math.hypot(dx,dz);
        if(len<1e-9)return;
        var a=projection.project(x0,camera.y(),z0);var b=projection.project(x1,camera.y(),z1);
        double screenLength=Math.hypot(b.x()-a.x(),b.y()-a.y());
        int steps=Math.max(2,Math.min(8,(int)Math.ceil(screenLength/24.0)));
        double px=x0,pz=z0;
        for(int i=1;i<=steps;i++){
            double t=i/(double)steps;
            double bend=MapAnnotationStyle.edgeOffset(x0,z0,x1,z1,t);
            double nx=x0+dx*t-dz/len*bend,nz=z0+dz*t+dx/len*bend;
            drawEdge(g,px,pz,nx,nz,color,(i%3)==0?1:2);
            px=nx;pz=nz;
        }
    }
    private void drawEdge(GuiGraphics g,double x0,double z0,double x1,double z1,int color){drawEdge(g,x0,z0,x1,z1,color,2);}
    private void drawEdge(GuiGraphics g,double x0,double z0,double x1,double z1,int color,int thickness){
        var a=projection.project(x0,camera.y(),z0);var b=projection.project(x1,camera.y(),z1);
        // Clip in screen space before submitting geometry, even at world-border extents.
        var segment=RegionLineClip.clip(width/2.0+a.x(),height/2.0+a.y(),width/2.0+b.x(),height/2.0+b.y(),width,height);
        if(segment==null)return;
        double dx=segment.x1()-segment.x0(),dy=segment.y1()-segment.y0();
        g.pose().pushPose();
        try{
            g.pose().translate(segment.x0(),segment.y0(),0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(dy,dx)));
            g.fill(0,-thickness/2,Math.max(1,(int)Math.ceil(Math.hypot(dx,dy))),thickness-thickness/2,color);
        }finally{g.pose().popPose();}
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        return mouseClicked(mx,my,button,hasControlDown());
    }
    boolean mouseClicked(double mx,double my,int button,boolean controlDown){
        // Middle button is unbound, including while another gesture is held.
        if(button!=0&&button!=1)return super.mouseClicked(mx,my,button);
        if(dragRegionVertex>=0)return true;
        orbit.cancel();gesture.cancel();
        var ui=ui();double ux=ui.logical(mx),uy=ui.logical(my);
        if(contextMenu.click(ux,uy,button,ui.width(),ui.height(),this::applyContext))return true;
        if(displayPanel.click(ux,uy,button,ui.width(),ui.height()))return true;
        if(viewPanel.click(ux,uy,button,ui.width(),ui.height(),selectingRegion,this::applyView)||layerPanel.click(ux,uy,button,ui.width(),ui.height()))return true;
        var draftAction=RegionDraftControls.at(draftControls(),ux,uy);
        if(draftAction!=null){
            if(button==0)switch(draftAction){
                case UNDO->undoRegionEdit();
                case REMOVE->removeRegionVertex();
                case FINISH->finishRegionDraft();
                case CANCEL->cancelRegionDraft();
            }
            return true;
        }
        var action=hud().actionAt(ux,uy);
        if(action!=null){if(button==0)activate(action);return true;}
        if(hud().header().contains(ux,uy)){
            if(button==0){layerPanel.close();viewPanel.close();displayPanel.close();setToolMenu(!toolMenuOpen);}
            return true;
        }
        if(hud().blocks(ux,uy))return true;
        if(toolMenuOpen){setToolMenu(false);return true;}
        if(button==0){
            cameraTransition.cancel();
            if(selectingRegion&&!controlDown){
                selectedRegionVertex=regionVertexAt(mx,my);
                if(selectedRegionVertex>=0){dragRegionVertex=selectedRegionVertex;dragRegionPreview=regionDraft.points().get(selectedRegionVertex);return true;}
            }
            if(controlDown){if(!selectingRegion)orbit.press(true,button,centerPivot());}
            else gesture.press(true,button);
            return true;
        }
        if(button!=1)return super.mouseClicked(mx,my,button);
        if(selectingRegion){
            if(camera.elevationDegrees()!=90||session.regions.busy()||session.regions.snapshot==null)return true;
            int[] end=blockAt(mx,my);
            if(editRegionBoundary){
                int vertex=regionVertexAt(mx,my);
                if(vertex>=0){selectedRegionVertex=vertex;return true;}
                int insertion=RegionDraftHit.edge(regionDraft.points(),camera,mx-width/2.0,my-height/2.0,Math.max(8,ui.scale()*6));
                if(insertion<0){regionDraftError=tr("polygon_edge_required");return true;}
                var result=regionDraft.insert(insertion,new RegionPolygon.Point(end[0],end[1]));regionEditResult(result);
                if(result==RegionDraft.Result.ADDED)selectedRegionVertex=insertion;
            }else addRegionPoint(end[0],end[1]);return true;
        }
        cameraTransition.cancel();
        Marker marker=null;
        if(session.markers.snapshot!=null&&!session.markers.busy()&&camera.equals(lastCamera)&&width==lastWidth&&height==lastHeight)
            for(var d:drawnMarkers)if(Math.abs(d.x-mx)<=d.radius&&Math.abs(d.y-my)<=d.radius){marker=d.marker;break;}
        picked=marker==null?session.pick(camera,mx-width/2.0,my-height/2.0):null;
        int[] at=blockAt(mx,my);
        boolean regionReady=session.regions.snapshot!=null&&!session.regions.busy()&&camera.elevationDegrees()==90;
        var regionSnapshot=session.regions.snapshot;
        NamedRegion region=null;
        if(regionSnapshot!=null&&(session.layers.visible(Layer.REGIONS)||session.layers.visible(Layer.REGION_BORDERS))){
            if(camera.elevationDegrees()==90){
                var point=camera.atHeight(mx-width/2.0,my-height/2.0,camera.y());
                region=NamedRegion.select(regionSnapshot.active(),point.x(),point.z());
            }else if(marker!=null)region=NamedRegion.select(regionSnapshot.active(),marker.x()+.5,marker.z()+.5);
            else if(picked!=null)region=NamedRegion.select(regionSnapshot.active(),picked.world().x(),picked.world().z());
        }
        gesture.cancel();orbit.cancel();
        contextMenu.open((int)ux,(int)uy,new V4ContextMenu.Target(marker,picked,at[0],at[1],region),session.markers.snapshot!=null&&!session.markers.busy(),regionReady,regionSnapshot!=null&&!session.regions.busy(),canRequestTeleport());
        return true;
    }
    private boolean canRequestTeleport(){
        return minecraft!=null&&minecraft.player!=null&&minecraft.getConnection()!=null&&!minecraft.player.isSpectator();
    }
    void openTeleport(net.minecraft.client.gui.screens.Screen parent,int x,int y,int z,MapTeleport.Mode mode){
        if(canRequestTeleport())minecraft.setScreen(new V5TeleportScreen(parent,this,session.dimension,x,y,z,mode));
    }
    private void applyContext(V4ContextMenu.Invocation invocation){
        var target=invocation.target();var marker=target.marker();var hit=target.hit();
        if(invocation.action()==MapContextLayout.Action.NEW_REGION){if(session.regions.snapshot!=null&&!session.regions.busy()){beginRegion();addRegionPoint(target.x(),target.z());}return;}
        if(invocation.action()==MapContextLayout.Action.EDIT_REGION||invocation.action()==MapContextLayout.Action.CENTER_REGION||invocation.action()==MapContextLayout.Action.COPY_REGION_NAME){
            var snapshot=session.regions.snapshot;var region=target.region();
            if(snapshot==null||region==null||!snapshot.active().contains(region))return;
            switch(invocation.action()){
                case EDIT_REGION->{if(!session.regions.busy())minecraft.setScreen(new V4RegionEditor(this,session.regions,region,region.minX(),region.minZ(),region.maxX(),region.maxZ()));}
                case CENTER_REGION->centerRegion(region);
                case COPY_REGION_NAME->minecraft.keyboardHandler.setClipboard(region.name());
                default->{}
            }
            return;
        }
        if(marker==null&&hit==null)return;
        var w=marker==null?hit.world():new MapCamera.World(marker.x(),marker.y(),marker.z());
        int x=(int)Math.floor(w.x()),y=(int)Math.floor(w.y()),z=(int)Math.floor(w.z());
        switch(invocation.action()){
            case TELEPORT->openTeleport(this,x,y,z,marker==null?MapTeleport.Mode.SURFACE:MapTeleport.Mode.EXACT);
            case ADD,EDIT->{
                if(session.markers.snapshot!=null&&!session.markers.busy()&&(marker==null||session.markers.snapshot.active().contains(marker)))
                    minecraft.setScreen(new V4MarkerEditor(this,session,marker,x,y,z,marker==null&&(hit.lod()!=0||hit.side())));
            }
            case CENTER->setCamera(new MapCamera(w.x(),w.y(),w.z(),camera.pixelsPerBlock(),camera.yawDegrees(),camera.elevationDegrees()));
            case COPY->minecraft.keyboardHandler.setClipboard(x+", "+y+", "+z);
            default->{}
        }
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){
        var ui=ui();double ux=ui.logical(dx),uy=ui.logical(dy);
        if(button==0&&selectingRegion&&dragRegionVertex>=0){
            int[] at=blockAt(mx,my);dragRegionPreview=new RegionPolygon.Point(at[0],at[1]);return true;
        }
        if(button==0&&orbit.active()){
            if(!selectingRegion)setCamera(orbit.drag(camera,button,dx,dy));
            return true;
        }
        if(button!=0)return super.mouseDragged(mx,my,button,dx,dy);
        if(contextMenu.drag()||displayPanel.drag(ux,uy,ui.width(),ui.height())||viewPanel.drag(ux,uy,ui.width(),ui.height())||layerPanel.drag(ux,uy,ui.width(),ui.height()))return true;
        if(!gesture.canPan(button))return true;
        var p=camera.atHeight(-dx,-dy,camera.y());
        setCamera(new MapCamera(p.x(),camera.y(),p.z(),camera.pixelsPerBlock(),camera.yawDegrees(),camera.elevationDegrees()));
        return true;
    }
    @Override public boolean mouseReleased(double mx,double my,int button){
        gesture.release(button);orbit.release(button);
        if(button==0&&selectingRegion&&dragRegionVertex>=0){
            if(dragRegionPreview!=null)regionEditResult(regionDraft.move(dragRegionVertex,dragRegionPreview));
            dragRegionVertex=-1;dragRegionPreview=null;return true;
        }
        if(button!=0){if(button==1&&contextMenu.release())return true;return super.mouseReleased(mx,my,button);}
        boolean contextRelease=contextMenu.release(),viewRelease=viewPanel.release(),layerRelease=layerPanel.release(),displayRelease=displayPanel.release();
        if(contextRelease||viewRelease||layerRelease||displayRelease)return true;
        return super.mouseReleased(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical){
        if(dragRegionVertex>=0)return true;
        orbit.cancel();var ui=ui();
        double ux=ui.logical(mx),uy=ui.logical(my);
        if(toolMenuOpen){if(!hud().blocks(ux,uy))setToolMenu(false);return true;}
        if(contextMenu.scroll(vertical,ui.width(),ui.height())||displayPanel.scroll(ux,uy,vertical,ui.width(),ui.height())||viewPanel.scroll(ux,uy,vertical,ui.width(),ui.height())||layerPanel.scroll(ux,uy,vertical,ui.width(),ui.height())||hud().blocks(ux,uy)||draftBlocks(ux,uy))return true;
        cameraTransition.cancel();
        double next=Math.max(minScale(),Math.min(16,camera.pixelsPerBlock()*Math.pow(1.25,vertical)));
        var hit=session.pick(camera,mx-width/2.0,my-height/2.0);
        var anchor=hit==null?camera.atHeight(mx-width/2.0,my-height/2.0,camera.y()):hit.world();
        setCamera(camera.zoomAt(next,anchor));return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(contextMenu.isOpen()){if(key==GLFW.GLFW_KEY_ESCAPE)contextMenu.close();return true;}
        if(toolMenuOpen&&key==GLFW.GLFW_KEY_ESCAPE){setToolMenu(false);return true;}
        if(key==GLFW.GLFW_KEY_O){activate(Action.SETTINGS);return true;}
        if(key==GLFW.GLFW_KEY_P){activate(Action.VIEW);return true;}
        if(key==GLFW.GLFW_KEY_L){activate(Action.LAYERS);return true;}
        if(displayPanel.isOpen()){if(key==GLFW.GLFW_KEY_ESCAPE)displayPanel.close();return true;}
        if(viewPanel.isOpen()){if(key==GLFW.GLFW_KEY_ESCAPE)viewPanel.close();return true;}
        if(layerPanel.isOpen()){if(key==GLFW.GLFW_KEY_ESCAPE)layerPanel.close();return true;}
        if(key==GLFW.GLFW_KEY_F3){diagnostics=!diagnostics;gesture.cancel();orbit.cancel();return true;}
        if(selectingRegion){
            if(key==GLFW.GLFW_KEY_ESCAPE){cancelRegionDraft();return true;}
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){finishRegionDraft();return true;}
            if(key==GLFW.GLFW_KEY_BACKSPACE||(key==GLFW.GLFW_KEY_Z&&hasControlDown())){undoRegionEdit();return true;}
            if(key==GLFW.GLFW_KEY_DELETE){removeRegionVertex();return true;}
            if(key==GLFW.GLFW_KEY_G||key==GLFW.GLFW_KEY_B||key==GLFW.GLFW_KEY_M)return true;
        }
        if(selectingRegion&&key==GLFW.GLFW_KEY_T)return true;
        if(key==GLFW.GLFW_KEY_G){minecraft.setScreen(new V4RegionManager(this,session.regions));return true;}
        if(key==GLFW.GLFW_KEY_H){session.layers.toggle(Layer.REGIONS);return true;}
        if(key==GLFW.GLFW_KEY_S){session.layers.toggle(Layer.STRUCTURES);return true;}
        if(key==GLFW.GLFW_KEY_B){minecraft.setScreen(new V4MarkerManager(this,session));return true;}
        if(key==GLFW.GLFW_KEY_V){session.layers.toggle(Layer.MARKERS);return true;}
        if(key==GLFW.GLFW_KEY_C){session.layers.toggle(Layer.CONTOURS);return true;}
        if(key==GLFW.GLFW_KEY_M){onClose();return true;}
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_5){applyView(MapViewOptions.styleAt(key-GLFW.GLFW_KEY_1));return true;}
        if(key==GLFW.GLFW_KEY_R){orbit.cancel();centerPlayer();return true;}
        if(key==GLFW.GLFW_KEY_T){applyView(MapViewOptions.nextTilt(cameraTransition.destination(camera)));return true;}
        if(key==GLFW.GLFW_KEY_Q||key==GLFW.GLFW_KEY_E){applyView(key==GLFW.GLFW_KEY_Q?Choice.ROTATE_LEFT:Choice.ROTATE_RIGHT);return true;}
        if(key==GLFW.GLFW_KEY_N){rotateAtCenter(0,90);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
}
