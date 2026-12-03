package com.wanstu.cartograph.v4;
import java.util.*;

/** Transient user-authored outline; cancellation never touches persisted regions. */
public final class RegionDraft {
    public enum Result { ADDED, DUPLICATE, LIMIT }
    private final List<RegionPolygon.Point> points=new ArrayList<>();
    public Result add(RegionPolygon.Point point){
        Objects.requireNonNull(point);
        if(points.contains(point))return Result.DUPLICATE;
        if(points.size()>=RegionPolygon.MAX_VERTICES)return Result.LIMIT;
        points.add(point);return Result.ADDED;
    }
    public boolean undo(){if(points.isEmpty())return false;points.removeLast();return true;}
    public List<RegionPolygon.Point> points(){return List.copyOf(points);}
    public int size(){return points.size();}
    public RegionPolygon finish(){return new RegionPolygon(points);}
}
