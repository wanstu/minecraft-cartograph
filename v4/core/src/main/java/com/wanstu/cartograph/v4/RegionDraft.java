package com.wanstu.cartograph.v4;
import java.util.*;

/** Transient outline with bounded undo. A single drag commits exactly one edit. */
public final class RegionDraft {
    public enum Result { ADDED, DUPLICATE, LIMIT, UNCHANGED }
    private static final int HISTORY_LIMIT=128;
    private final List<RegionPolygon.Point> points=new ArrayList<>();
    private final Deque<List<RegionPolygon.Point>> history=new ArrayDeque<>();
    public RegionDraft(){}
    public RegionDraft(List<RegionPolygon.Point> initial){points.addAll(new RegionPolygon(initial).points());}
    public static RegionDraft fromRegion(NamedRegion region){
        if(region.polygon()!=null)return new RegionDraft(region.polygon().points());
        return new RegionDraft(List.of(new RegionPolygon.Point(region.minX(),region.minZ()),
            new RegionPolygon.Point(Math.addExact(region.maxX(),1),region.minZ()),
            new RegionPolygon.Point(Math.addExact(region.maxX(),1),Math.addExact(region.maxZ(),1)),
            new RegionPolygon.Point(region.minX(),Math.addExact(region.maxZ(),1))));
    }
    private void remember(){
        if(history.size()==HISTORY_LIMIT)history.removeFirst();
        history.addLast(List.copyOf(points));
    }
    public Result add(RegionPolygon.Point point){return insert(points.size(),point);}
    public Result insert(int index,RegionPolygon.Point point){
        Objects.checkIndex(index,points.size()+1);Objects.requireNonNull(point);
        if(points.contains(point))return Result.DUPLICATE;
        if(points.size()>=RegionPolygon.MAX_VERTICES)return Result.LIMIT;
        remember();points.add(index,point);return Result.ADDED;
    }
    public Result move(int index,RegionPolygon.Point point){
        Objects.checkIndex(index,points.size());Objects.requireNonNull(point);
        if(points.get(index).equals(point))return Result.UNCHANGED;
        if(points.contains(point))return Result.DUPLICATE;
        remember();points.set(index,point);return Result.ADDED;
    }
    public boolean remove(int index){
        if(index<0||index>=points.size())return false;
        remember();points.remove(index);return true;
    }
    public boolean canUndo(){return !history.isEmpty();}
    public boolean undo(){if(!canUndo())return false;points.clear();points.addAll(history.removeLast());return true;}
    public List<RegionPolygon.Point> points(){return List.copyOf(points);}
    public int size(){return points.size();}
    public RegionPolygon finish(){return new RegionPolygon(points);}
}
