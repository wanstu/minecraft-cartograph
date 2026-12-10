package com.wanstu.cartograph.v4;

/** Presentation preferences only; world projection and collection are independent. */
public final class MapDisplaySettings {
    private double ui=1,labels=1,markers=1;
    private boolean followZoom;
    private MapRenderQuality quality=MapRenderQuality.defaults();
    private MapAnnotationMotion.Mode annotationMode=MapAnnotationMotion.Mode.AUTO;
    private boolean annotationAnimations=true,cameraAnimations=true;
    public double ui(){return ui;}
    public double labels(){return labels;}
    public double markers(){return markers;}
    public boolean followZoom(){return followZoom;}
    public void ui(double value){ui=bounded(value,1,20);}
    public void labels(double value){labels=bounded(value,.5,4);}
    public void markers(double value){markers=bounded(value,.5,4);}
    public void followZoom(boolean value){followZoom=value;}
    public MapAnnotationMotion.Mode annotationMode(){return annotationMode;}
    public void annotationMode(MapAnnotationMotion.Mode value){annotationMode=java.util.Objects.requireNonNull(value);}
    public boolean annotationAnimations(){return annotationAnimations;}
    public void annotationAnimations(boolean value){annotationAnimations=value;}
    public boolean cameraAnimations(){return cameraAnimations;}
    public void cameraAnimations(boolean value){cameraAnimations=value;}
    public MapRenderQuality quality(){return quality;}
    public void quality(MapRenderQuality value){quality=java.util.Objects.requireNonNull(value);}
    public void reset(){ui=labels=markers=1;followZoom=false;annotationMode=MapAnnotationMotion.Mode.AUTO;annotationAnimations=true;cameraAnimations=true;quality=MapRenderQuality.defaults();}
    private static double bounded(double value,double min,double max){
        if(!Double.isFinite(value))throw new IllegalArgumentException("Scale");
        return Math.max(min,Math.min(max,value));
    }
    /** Keep controls usable in small windows; requested scale is retained for larger windows. */
    public double effectiveUi(int width,int height){
        return Math.min(ui,Math.max(1,Math.min(width/320.0,height/180.0)));
    }
    public int markerSize(double pixelsPerBlock){
        double relative=followZoom?Math.max(.5,Math.min(2,Math.sqrt(pixelsPerBlock))):1;
        return Math.max(7,Math.min(56,(int)Math.round(20*markers*relative)));
    }
    public int markerRadius(double pixelsPerBlock){return symbolRadius(markerSize(pixelsPerBlock));}
    public int structureSize(double pixelsPerBlock){return Math.max(7,(int)Math.round(markerSize(pixelsPerBlock)*.8));}
    public static int symbolRadius(int size){return (size+1)/2+1;}
    /** Map labels use integral physical glyph scaling rather than fractional enlargement. */
    public double mapLabelScale(double guiScale){
        if(!Double.isFinite(guiScale)||guiScale<1)throw new IllegalArgumentException("GUI scale");
        return Math.max(1,Math.round(labels*1.25*guiScale))/guiScale;
    }
    public record Ui(double scale,int width,int height){
        public static Ui of(MapDisplaySettings settings,int width,int height){
            double scale=settings.effectiveUi(width,height);
            return new Ui(scale,Math.max(1,(int)Math.floor(width/scale)),Math.max(1,(int)Math.floor(height/scale)));
        }
        /** Fit a fixed-minimum panel without altering the saved UI preference or map HUD. */
        public static Ui fit(MapDisplaySettings settings,int width,int height,int minWidth,int minHeight){
            if(minWidth<1||minHeight<1)throw new IllegalArgumentException("Minimum viewport");
            double scale=Math.min(settings.effectiveUi(width,height),Math.min(Math.max(1,width)/(double)minWidth,Math.max(1,height)/(double)minHeight));
            return new Ui(scale,Math.max(minWidth,(int)Math.floor(width/scale+1e-9)),Math.max(minHeight,(int)Math.floor(height/scale+1e-9)));
        }
        public double logical(double coordinate){return coordinate/scale;}
        public int pixel(double logical){return (int)Math.round(logical*scale);}
    }
}
