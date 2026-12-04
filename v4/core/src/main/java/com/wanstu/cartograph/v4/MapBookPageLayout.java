package com.wanstu.cartograph.v4;

import java.util.*;

/**
 * Physical map-book coverage. One page covers 128x128 blocks (8x8 Minecraft
 * chunks). Pages are added in the initial 25-page prototype survey order; the
 * first page is anchored to the 128-block cell where the book is first used.
 */
public final class MapBookPageLayout {
    public static final int PAGE_BLOCKS=128;
    public static final int CHUNK_BLOCKS=16;
    public static final int CHUNKS_PER_PAGE=PAGE_BLOCKS/CHUNK_BLOCKS;
    public static final int MAX_PAGES=25;
    public record Offset(int x,int z){}
    public record Bounds(long minX,long minZ,long maxX,long maxZ){}
    private static final List<Offset> ORDER=List.of(
        new Offset(0,0),new Offset(-1,0),new Offset(0,1),new Offset(-1,1),
        new Offset(1,0),new Offset(1,1),new Offset(0,-1),new Offset(-1,-1),
        new Offset(1,-1),new Offset(0,2),new Offset(-2,0),new Offset(-2,1),
        new Offset(-1,2),new Offset(1,2),new Offset(2,0),new Offset(2,1),
        new Offset(0,-2),new Offset(-1,-2),new Offset(-2,-1),new Offset(2,-1),
        new Offset(-2,2),new Offset(-1,3),new Offset(0,3),new Offset(1,3),
        new Offset(2,2)
    );
    private MapBookPageLayout(){}
    public static List<Offset> order(){return ORDER;}
    public static int clampPages(int pages){return Math.max(1,Math.min(MAX_PAGES,pages));}
    public static Offset offset(int pageIndex){
        if(pageIndex<0||pageIndex>=MAX_PAGES)throw new IndexOutOfBoundsException("page "+pageIndex);
        return ORDER.get(pageIndex);
    }
    public static Bounds bounds(int originPageX,int originPageZ,int pageIndex){
        var o=offset(pageIndex);
        long x=(long)(originPageX+o.x())*PAGE_BLOCKS,z=(long)(originPageZ+o.z())*PAGE_BLOCKS;
        return new Bounds(x,z,x+PAGE_BLOCKS-1,z+PAGE_BLOCKS-1);
    }
    /** Returns the zero-based page index covering a chunk, or -1 if not purchased. */
    public static int pageIndexForChunk(int originPageX,int originPageZ,int pages,int chunkX,int chunkZ){
        int pageX=Math.floorDiv(chunkX,CHUNKS_PER_PAGE),pageZ=Math.floorDiv(chunkZ,CHUNKS_PER_PAGE);
        int count=clampPages(pages);
        for(int i=0;i<count;i++){
            var o=ORDER.get(i);
            if(pageX==originPageX+o.x()&&pageZ==originPageZ+o.z())return i;
        }
        return -1;
    }
    public static boolean coversChunk(int originPageX,int originPageZ,int pages,int chunkX,int chunkZ){
        return pageIndexForChunk(originPageX,originPageZ,pages,chunkX,chunkZ)>=0;
    }
    /** Only the selected 128x128 atlas page's sixteen exact presentation tiles.
     * The archive and global geography are not restricted by book ownership. */
    public static List<RegionPageStore.Key> renderKeys(int originPageX,int originPageZ,int pageIndex){
        var b=bounds(originPageX,originPageZ,pageIndex);
        int x=Math.toIntExact(Math.floorDiv(b.minX(),32)),z=Math.toIntExact(Math.floorDiv(b.minZ(),32));
        var keys=new ArrayList<RegionPageStore.Key>(16);
        for(int dz=0;dz<4;dz++)for(int dx=0;dx<4;dx++)keys.add(new RegionPageStore.Key(0,x+dx,z+dz));
        return List.copyOf(keys);
    }
    public static int originPageX(double blockX){return Math.floorDiv((int)Math.floor(blockX),PAGE_BLOCKS);}
    public static int originPageZ(double blockZ){return Math.floorDiv((int)Math.floor(blockZ),PAGE_BLOCKS);}
    /** Locate a purchased page at the player position, or -1 outside coverage. */
    public static int pageAt(int originX,int originZ,int pages,double x,double z){
        if(!Double.isFinite(x)||!Double.isFinite(z))return -1;
        for(int i=0;i<clampPages(pages);i++){
            var b=bounds(originX,originZ,i);
            if(x>=b.minX()&&x<b.maxX()+1.&&z>=b.minZ()&&z<b.maxZ()+1.)return i;
        }
        return -1;
    }
}
