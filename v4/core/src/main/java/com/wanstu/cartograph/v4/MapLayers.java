package com.wanstu.cartograph.v4;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Render-owned visibility state, independent of geography, style and camera. */
public final class MapLayers {
    public enum Layer { CONTOURS, MARKERS, STRUCTURES, REGIONS, REGION_BORDERS }
    private final EnumSet<Layer> visible=EnumSet.of(Layer.MARKERS,Layer.STRUCTURES,Layer.REGIONS);
    private int categories=StructureCatalog.ALL_CATEGORIES;
    private int markerCategories=MarkerStore.ALL_CATEGORIES;
    public static final int MAX_CUSTOM_FILTERS=1024;
    private final Set<String> hiddenCustomMarkerCategories=new LinkedHashSet<>();
    private long markerVisibilityRevision;
    private boolean customMarkerCategoriesDefaultVisible=true;
    public static final int ALL_LAYERS=(1<<Layer.values().length)-1;
    public int mask(){int mask=0;for(var layer:visible)mask|=1<<layer.ordinal();return mask;}
    public void restore(int mask,int categories){
        if((mask&~ALL_LAYERS)!=0||(categories&~StructureCatalog.ALL_CATEGORIES)!=0)throw new IllegalArgumentException("Layer mask");
        visible.clear();for(var layer:Layer.values())if((mask&(1<<layer.ordinal()))!=0)visible.add(layer);
        this.categories=categories;
    }
    public boolean visible(Layer layer){return visible.contains(layer);}
    public void toggle(Layer layer){if(!visible.remove(layer))visible.add(layer);}
    public int categoryMask(){return categories;}
    public boolean categoryVisible(StructureCatalog.Category category){return (categories&StructureCatalog.bit(category))!=0;}
    public void toggleCategory(StructureCatalog.Category category){categories^=StructureCatalog.bit(category);}
    public void setAllCategories(boolean enabled){categories=enabled?StructureCatalog.ALL_CATEGORIES:0;}
    public int markerCategoryMask(){return markerCategories;}
    public void restoreMarkerCategories(int mask){
        if((mask&~MarkerStore.ALL_CATEGORIES)!=0)throw new IllegalArgumentException("Marker category mask");
        markerCategories=mask;markerVisibilityRevision++;
    }
    public boolean markerCategoryVisible(MarkerStore.Category category){return (markerCategories&MarkerStore.bit(category))!=0;}
    public void toggleMarkerCategory(MarkerStore.Category category){markerCategories^=MarkerStore.bit(category);markerVisibilityRevision++;}
    public boolean markerCategoryVisible(String categoryId){
        if(MarkerStore.isBuiltinId(categoryId)){
            try{return markerCategoryVisible(MarkerStore.Category.valueOf(categoryId.substring("builtin:".length())));}
            catch(IllegalArgumentException e){return false;}
        }
        return customMarkerCategoriesDefaultVisible!=hiddenCustomMarkerCategories.contains(categoryId);
    }
    public void toggleMarkerCategory(String categoryId){
        if(MarkerStore.isBuiltinId(categoryId)){
            try{toggleMarkerCategory(MarkerStore.Category.valueOf(categoryId.substring("builtin:".length())));}catch(IllegalArgumentException ignored){}
        }else {
            if(!hiddenCustomMarkerCategories.remove(categoryId)){
                if(hiddenCustomMarkerCategories.size()>=MAX_CUSTOM_FILTERS)hiddenCustomMarkerCategories.remove(hiddenCustomMarkerCategories.iterator().next());
                hiddenCustomMarkerCategories.add(categoryId);
            }
            markerVisibilityRevision++;
        }
    }
    public void setAllMarkerCategories(boolean enabled){markerCategories=enabled?MarkerStore.ALL_CATEGORIES:0;customMarkerCategoriesDefaultVisible=enabled;hiddenCustomMarkerCategories.clear();markerVisibilityRevision++;}
    public boolean customMarkerCategoriesDefaultVisible(){return customMarkerCategoriesDefaultVisible;}
    public Set<String> customMarkerCategoryOverrides(){return Set.copyOf(hiddenCustomMarkerCategories);}
    public long markerVisibilityRevision(){return markerVisibilityRevision;}
    public List<String> orderedCustomMarkerCategoryOverrides(){return List.copyOf(hiddenCustomMarkerCategories);}
    public void forgetCustomMarkerCategory(String id){if(hiddenCustomMarkerCategories.remove(id))markerVisibilityRevision++;}
    public void restoreCustomMarkerCategoryVisibility(boolean defaultVisible,java.util.Collection<String> overrides){
        if(overrides.size()>MAX_CUSTOM_FILTERS)throw new IllegalArgumentException("Custom marker category filters");
        var checked=new LinkedHashSet<String>();
        for(String id:overrides){
            try{if(!java.util.UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException("Category ID");}
            catch(RuntimeException e){throw new IllegalArgumentException("Category ID",e);}
            checked.add(id);
        }
        customMarkerCategoriesDefaultVisible=defaultVisible;hiddenCustomMarkerCategories.clear();hiddenCustomMarkerCategories.addAll(checked);markerVisibilityRevision++;
    }
    public boolean markerVisible(MarkerStore.Marker marker){return visible(Layer.MARKERS)&&markerCategoryVisible(marker.categoryId());}
    public boolean structuresActive(){return visible(Layer.STRUCTURES)&&categories!=0;}
}
