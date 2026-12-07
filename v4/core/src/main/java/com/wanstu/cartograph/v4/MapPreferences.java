package com.wanstu.cartograph.v4;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32C;

/** Small versioned client-only preferences. No world identifiers or coordinates on disk. */
public record MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,
    boolean followZoom,int markerCategories,boolean customMarkerCategoriesDefaultVisible,List<String> customMarkerCategoryOverrides,MapAnnotationMotion.Mode annotationMode,boolean annotationAnimations,boolean cameraAnimations,MapRenderQuality quality){
    private static final int MAGIC=0x43563450,VERSION=8,LEGACY_LENGTH=49,V2_LENGTH=53,MAX_LENGTH=65536;
    public MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,boolean followZoom){
        this(style,layers,categories,ui,labels,markers,followZoom,MarkerStore.ALL_CATEGORIES,true,List.of());
    }
    public MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,boolean followZoom,int markerCategories){
        this(style,layers,categories,ui,labels,markers,followZoom,markerCategories,true,List.of());
    }
    public MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,boolean followZoom,int markerCategories,boolean customMarkerCategoriesDefaultVisible,List<String> customMarkerCategoryOverrides){
        this(style,layers,categories,ui,labels,markers,followZoom,markerCategories,customMarkerCategoriesDefaultVisible,customMarkerCategoryOverrides,MapAnnotationMotion.Mode.AUTO,true,true);
    }
    public MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,boolean followZoom,int markerCategories,boolean customMarkerCategoriesDefaultVisible,List<String> customMarkerCategoryOverrides,MapAnnotationMotion.Mode annotationMode,boolean annotationAnimations){
        this(style,layers,categories,ui,labels,markers,followZoom,markerCategories,customMarkerCategoriesDefaultVisible,customMarkerCategoryOverrides,annotationMode,annotationAnimations,true);
    }
    public MapPreferences(MapRaster.Style style,int layers,int categories,double ui,double labels,double markers,boolean followZoom,int markerCategories,boolean customMarkerCategoriesDefaultVisible,List<String> customMarkerCategoryOverrides,MapAnnotationMotion.Mode annotationMode,boolean annotationAnimations,boolean cameraAnimations){
        this(style,layers,categories,ui,labels,markers,followZoom,markerCategories,customMarkerCategoriesDefaultVisible,customMarkerCategoryOverrides,annotationMode,annotationAnimations,cameraAnimations,MapRenderQuality.defaults());
    }
    public MapPreferences{
        Objects.requireNonNull(quality);Objects.requireNonNull(style);Objects.requireNonNull(annotationMode);customMarkerCategoryOverrides=List.copyOf(customMarkerCategoryOverrides);
        if(!style.worldTheme()||(layers&~MapLayers.ALL_LAYERS)!=0||(categories&~StructureCatalog.ALL_CATEGORIES)!=0||
            (markerCategories&~MarkerStore.ALL_CATEGORIES)!=0||!between(ui,1,20)||!between(labels,.5,4)||!between(markers,.5,4)||
            customMarkerCategoryOverrides.size()>MapLayers.MAX_CUSTOM_FILTERS||
            new HashSet<>(customMarkerCategoryOverrides).size()!=customMarkerCategoryOverrides.size())
            throw new IllegalArgumentException("Invalid map preferences");
        for(String id:customMarkerCategoryOverrides){
            try{if(!UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("Category ID");}
            catch(RuntimeException e){throw new IllegalArgumentException("Category ID",e);}
        }
    }
    private static boolean between(double v,double min,double max){return Double.isFinite(v)&&v>=min&&v<=max;}
    public static MapPreferences capture(MapRaster.Style style,MapLayers layers,MapDisplaySettings display){
        return new MapPreferences(style,layers.mask(),layers.categoryMask(),display.ui(),display.labels(),display.markers(),
            display.followZoom(),layers.markerCategoryMask(),layers.customMarkerCategoriesDefaultVisible(),layers.orderedCustomMarkerCategoryOverrides(),display.annotationMode(),display.annotationAnimations(),display.cameraAnimations(),display.quality());
    }
    public static MapPreferences defaults(){return capture(MapRaster.Style.SATELLITE_MODERN,new MapLayers(),new MapDisplaySettings());}
    public void apply(MapLayers layerState,MapDisplaySettings display){
        layerState.restore(layers,categories);layerState.restoreMarkerCategories(markerCategories);
        layerState.restoreCustomMarkerCategoryVisibility(customMarkerCategoriesDefaultVisible,customMarkerCategoryOverrides);
        display.ui(ui);display.labels(labels);display.markers(markers);display.followZoom(followZoom);display.annotationMode(annotationMode);display.annotationAnimations(annotationAnimations);display.cameraAnimations(cameraAnimations);display.quality(quality);
    }
    public static MapPreferences read(Path path)throws IOException{
        if(!Files.exists(path))return defaults();
        long length=Files.size(path);if(length<LEGACY_LENGTH||length>MAX_LENGTH)throw new IOException("Invalid preferences length");
        byte[] data=Files.readAllBytes(path);
        CRC32C crc=new CRC32C();crc.update(data,0,data.length-4);
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            if(in.readInt()!=MAGIC)throw new IOException("Unknown preferences format");
            int version=in.readInt();
            if(version<1||version>VERSION)throw new IOException("Unknown preferences format");
            if(version==1&&data.length!=LEGACY_LENGTH||version==2&&data.length!=V2_LENGTH)throw new IOException("Invalid preferences length");
            int style=in.readInt(),layers=in.readInt(),categories=in.readInt();
            double ui=in.readDouble(),labels=in.readDouble(),markers=in.readDouble();
            int follow=in.readUnsignedByte();
            int markerCategories=version>=2?in.readInt():MarkerStore.ALL_CATEGORIES;
            boolean customDefault=true;List<String> overrides=List.of();
            if(version>=3){
                customDefault=in.readBoolean();int count=version>=4?in.readUnsignedShort():in.readUnsignedByte();
                if(count>MapLayers.MAX_CUSTOM_FILTERS)throw new IOException("Custom category filter count");
                var list=new ArrayList<String>(count);for(int i=0;i<count;i++)list.add(in.readUTF());overrides=List.copyOf(list);
            }
            int mode=version>=5?in.readUnsignedByte():0,animations=version>=5?in.readUnsignedByte():1;
            if(mode>=MapAnnotationMotion.Mode.values().length||animations>1)throw new IOException("Invalid annotation preference");
            int cameraMotion=version>=6?in.readUnsignedByte():1;
            if(cameraMotion>1)throw new IOException("Invalid camera animation preference");
            MapRenderQuality quality=MapRenderQuality.defaults();
            if(version>=7){
                int preset=in.readUnsignedByte();var values=new ArrayList<Integer>(44);
                if(preset>=MapRenderQuality.Preset.values().length)throw new IOException("Invalid quality preset");
                for(int i=0;i<44;i++)values.add(in.readUnsignedByte());
                try{
                    quality=new MapRenderQuality(MapRenderQuality.Preset.values()[preset],values);
                    if(version>=8)for(var p:MapRenderQuality.Preset.values())quality=quality.withModelPixels(p,in.readUnsignedByte());
                }
                catch(IllegalArgumentException ex){throw new IOException("Invalid render quality",ex);}
            }
            int stored=in.readInt();
            if(stored!=(int)crc.getValue()||in.available()!=0||style<0||style>=MapRaster.Style.BOOK_MONOCHROME.ordinal()||follow>1)
                throw new IOException("Invalid preferences checksum or value");
            try{return new MapPreferences(MapRaster.Style.values()[style],layers,categories,ui,labels,markers,follow==1,
                markerCategories,customDefault,overrides,MapAnnotationMotion.Mode.values()[mode],animations==1,cameraMotion==1,quality);}
            catch(IllegalArgumentException ex){throw new IOException("Invalid preferences",ex);}
        }
    }
    /** Atomic replacement. Failure leaves the previous file intact. */
    public void write(Path path)throws IOException{
        path=path.toAbsolutePath();Files.createDirectories(path.getParent());
        int version=(!customMarkerCategoriesDefaultVisible||!customMarkerCategoryOverrides.isEmpty())?(customMarkerCategoryOverrides.size()>255?4:3):
            markerCategories==MarkerStore.ALL_CATEGORIES&&(layers&(1<<MapLayers.Layer.REGION_BORDERS.ordinal()))==0?1:2;
        if(annotationMode!=MapAnnotationMotion.Mode.AUTO||!annotationAnimations)version=5;
        if(!cameraAnimations)version=6;
        if(!quality.equals(MapRenderQuality.defaults()))version=quality.modelPixels().equals(MapRenderQuality.defaults().modelPixels())?7:8;
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);out.writeInt(version);out.writeInt(style.ordinal());out.writeInt(layers);out.writeInt(categories);
            out.writeDouble(ui);out.writeDouble(labels);out.writeDouble(markers);out.writeByte(followZoom?1:0);
            if(version>=2)out.writeInt(markerCategories);
            if(version>=3){out.writeBoolean(customMarkerCategoriesDefaultVisible);if(version>=4)out.writeShort(customMarkerCategoryOverrides.size());else out.writeByte(customMarkerCategoryOverrides.size());for(String id:customMarkerCategoryOverrides)out.writeUTF(id);}
            if(version>=5){out.writeByte(annotationMode.ordinal());out.writeByte(annotationAnimations?1:0);}
            if(version>=6)out.writeByte(cameraAnimations?1:0);
            if(version>=7){out.writeByte(quality.selected().ordinal());for(int value:quality.values())out.writeByte(value);}
            if(version>=8)for(int pixels:quality.modelPixels())out.writeByte(pixels);
            out.flush();byte[] data=bytes.toByteArray();CRC32C crc=new CRC32C();crc.update(data,0,data.length);out.writeInt((int)crc.getValue());
        }
        if(bytes.size()>MAX_LENGTH)throw new IOException("Preferences too large");
        Path tmp=Files.createTempFile(path.getParent(),"cartograph-v4-prefs-",".tmp");
        try{
            try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE)){var b=ByteBuffer.wrap(bytes.toByteArray());while(b.hasRemaining())ch.write(b);ch.force(true);}
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
}
