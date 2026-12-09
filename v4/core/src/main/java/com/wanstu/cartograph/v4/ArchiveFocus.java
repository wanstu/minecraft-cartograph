package com.wanstu.cartograph.v4;

import java.util.*;
import static com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;
import static com.wanstu.cartograph.v4.RegionPageStore.Key;

/** Immutable priority hint. Never limits authoritative saved-world discovery. */
public record ArchiveFocus(int x,int z,int minX,int minZ,int maxX,int maxZ) {
    private static final int LIMIT=1_875_000;
    public ArchiveFocus{
        if(minX>maxX||minZ>maxZ||minX < -LIMIT||minZ < -LIMIT||maxX>=LIMIT||maxZ>=LIMIT
                ||x<minX||x>maxX||z<minZ||z>maxZ)
            throw new IllegalArgumentException("Archive focus bounds");
    }
    public static ArchiveFocus around(int x,int z){
        x=Math.clamp(x,-LIMIT,LIMIT-1);z=Math.clamp(z,-LIMIT,LIMIT-1);
        return new ArchiveFocus(x,z,Math.max(-LIMIT,x-12),Math.max(-LIMIT,z-12),
            Math.min(LIMIT-1,x+11),Math.min(LIMIT-1,z+11));
    }
    /** Cover every requested render page, including conservative raised-view padding.
     * Quantize only the ordering anchor to avoid resetting on every mouse movement. */
    public static ArchiveFocus fromView(double blockX,double blockZ,List<Key> keys){
        if(keys.isEmpty())throw new IllegalArgumentException("Empty view");
        long a=Long.MAX_VALUE,b=a,c=Long.MIN_VALUE,d=c;
        for(var k:keys){
            long size=2L<<k.lod();
            a=Math.min(a,k.x()*size);b=Math.min(b,k.z()*size);
            c=Math.max(c,(k.x()+1L)*size-1);d=Math.max(d,(k.z()+1L)*size-1);
        }
        int minX=(int)Math.clamp(a,-LIMIT,LIMIT-1),minZ=(int)Math.clamp(b,-LIMIT,LIMIT-1);
        int maxX=(int)Math.clamp(c,-LIMIT,LIMIT-1),maxZ=(int)Math.clamp(d,-LIMIT,LIMIT-1);
        int x=Math.clamp(Math.floorDiv((int)Math.floor(blockX/16),4)*4+2,minX,maxX);
        int z=Math.clamp(Math.floorDiv((int)Math.floor(blockZ/16),4)*4+2,minZ,maxZ);
        return new ArchiveFocus(x,z,minX,minZ,maxX,maxZ);
    }
    public long area(){return (maxX-minX+1L)*(maxZ-minZ+1L);}
    boolean intersectsRegion(int rx,int rz){
        long a=32L*rx,b=32L*rz;
        return a<=maxX&&a+31>=minX&&b<=maxZ&&b+31>=minZ;
    }
    boolean contains(int cx,int cz){return cx>=minX&&cx<=maxX&&cz>=minZ&&cz<=maxZ;}
    /** Near views use exact center-first ordering; coarse views discover actual
     * region files instead of enumerating millions of empty chunk coordinates. */
    static final class Cursor implements AutoCloseable{
        private static final int NEAR_LIMIT=16384,REGION_SCAN_LIMIT=32;
        private final ArchiveFocus focus;
        private Iterator<Position> positions;
        private java.nio.file.DirectoryStream<java.nio.file.Path> directory;
        private Iterator<java.nio.file.Path> files;
        private final ArrayDeque<java.nio.file.Path> priorityRegions=new ArrayDeque<>();
        private final Set<java.nio.file.Path> prioritized=new HashSet<>();
        private boolean exhausted;
        Cursor(ArchiveFocus focus,java.nio.file.Path regions)throws java.io.IOException{
            this.focus=focus;
            if(focus.area()<=NEAR_LIMIT){
                positions=ordered(focus.minX,focus.minZ,focus.maxX,focus.maxZ).iterator();
            }else if(java.nio.file.Files.notExists(regions)){
                exhausted=true;
            }else{
                directory=java.nio.file.Files.newDirectoryStream(regions,"r.*.*.mca");
                files=directory.iterator();
                // Directory enumeration order is not geographic. Visit the anchor
                // region and its immediate neighbors before scanning distant files.
                int rx=Math.floorDiv(focus.x,32),rz=Math.floorDiv(focus.z,32);
                for(int radius=0;radius<=1;radius++){
                    for(int dz=-radius;dz<=radius;dz++)for(int dx=-radius;dx<=radius;dx++){
                        if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
                        if(!focus.intersectsRegion(rx+dx,rz+dz))continue;
                        var p=regions.resolve("r."+(rx+dx)+"."+(rz+dz)+".mca");
                        if(java.nio.file.Files.isRegularFile(p)){
                            priorityRegions.add(p);prioritized.add(p);
                        }
                    }
                }
            }
        }
        private List<Position> ordered(int x0,int z0,int x1,int z1){
            var result=new ArrayList<Position>();
            for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++)result.add(new Position(x,z));
            result.sort(Comparator.comparingLong(p->{
                long dx=(long)p.x()-focus.x,dz=(long)p.z()-focus.z;
                return dx*dx+dz*dz;
            }));
            return result;
        }
        boolean exhausted(){return exhausted;}
        List<Position> next(int max)throws java.io.IOException{
            if(exhausted)return List.of();
            var result=new ArrayList<Position>(max);
            int scanned=0;
            try{
                while(result.size()<max){
                    if(positions!=null&&positions.hasNext()){
                        result.add(positions.next());continue;
                    }
                    if(priorityRegions.isEmpty()&&(files==null||!files.hasNext())){
                        exhausted=true;close();break;
                    }
                    if(scanned++>=REGION_SCAN_LIMIT)break;
                    boolean priority=!priorityRegions.isEmpty();
                    var p=priority?priorityRegions.removeFirst():files.next();
                    if(!priority&&prioritized.contains(p))continue;
                    String[] a=p.getFileName().toString().split("\\.");
                    if(a.length!=4)continue;
                    int rx,rz;
                    try{rx=Integer.parseInt(a[1]);rz=Integer.parseInt(a[2]);}
                    catch(NumberFormatException ignored){continue;}
                    if(!focus.intersectsRegion(rx,rz))continue;
                    // Read the header only. Missing chunk slots do not consume
                    // scan budgets in large views; proto classification remains
                    // the authoritative verified decode's responsibility.
                    try(var r=new AnvilRegionReader(p,rx,rz)){
                        var candidates=new ArrayList<Position>();
                        for(var c:r.discover())if(focus.contains(c.x(),c.z()))candidates.add(new Position(c.x(),c.z()));
                        candidates.sort(Comparator.comparingLong(c->{
                            long dx=(long)c.x()-focus.x,dz=(long)c.z()-focus.z;
                            return dx*dx+dz*dz;
                        }));
                        positions=candidates.iterator();
                    }catch(java.io.IOException ignored){/* normal archive discovery owns errors and retries */}
                }
            }catch(java.nio.file.DirectoryIteratorException e){throw e.getCause();}
            return result;
        }
        @Override public void close()throws java.io.IOException{
            if(directory!=null){var d=directory;directory=null;files=null;d.close();}
        }
    }
}
