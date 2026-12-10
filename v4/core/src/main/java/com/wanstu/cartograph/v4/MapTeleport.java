package com.wanstu.cartograph.v4;

/** Server-side teleport policy. Never trusts client altitude for surface mode. */
public final class MapTeleport {
    private MapTeleport(){}
    public static final int WORLD_LIMIT=29_999_984;
    public enum Mode { SURFACE, EXACT }
    public enum Result { SUCCESS, UNAVAILABLE, FORBIDDEN, DIMENSION_CHANGED, OUT_OF_BOUNDS, NOT_LOADED, NOT_GENERATED, UNSAFE, FAILED, CANCELLED, TIMEOUT }
    public static final long SERVER_TIMEOUT_NANOS=15_000_000_000L,CLIENT_TIMEOUT_NANOS=25_000_000_000L,CANCEL_WAIT_NANOS=5_000_000_000L;
    /** Monotonic elapsed-time check; valid even across nanoTime wraparound. */
    public static boolean expired(long started,long now,long duration){return now-started>=duration;}
    public record Request(String dimension,int x,int y,int z,Mode mode){
        public Request{java.util.Objects.requireNonNull(dimension);java.util.Objects.requireNonNull(mode);}
    }
    public static Result validate(Request request,String dimension,boolean permitted,int minY,int maxY){
        if(!permitted)return Result.FORBIDDEN;
        if(!request.dimension().equals(dimension))return Result.DIMENSION_CHANGED;
        if(Math.abs((long)request.x())>WORLD_LIMIT||Math.abs((long)request.z())>WORLD_LIMIT||
            request.mode()==Mode.EXACT&&(request.y()<minY+1||request.y()>=maxY-1))return Result.OUT_OF_BOUNDS;
        return Result.SUCCESS;
    }
    public record Chunk(int x,int z){}
    /** Only chunks intersecting the player's 1-block safety footprint. */
    public static java.util.List<Chunk> footprint(int x,int z){
        var out=new java.util.ArrayList<Chunk>(4);
        int minX=Math.floorDiv(x-1,16),maxX=Math.floorDiv(x+1,16);
        int minZ=Math.floorDiv(z-1,16),maxZ=Math.floorDiv(z+1,16);
        for(int cx=minX;cx<=maxX;cx++)for(int cz=minZ;cz<=maxZ;cz++)out.add(new Chunk(cx,cz));
        return java.util.List.copyOf(out);
    }
    @FunctionalInterface public interface Safe {boolean test(int y);}
    public static Integer landing(Request request,int surface,int minY,int maxY,Safe safe){
        if(request.mode()==Mode.EXACT)return request.y()>=minY+1&&request.y()<maxY-1&&safe.test(request.y())?request.y():null;
        int start=Math.min(maxY-2,Math.max(minY+1,surface));
        // Only descend a bounded distance from the real surface. No deep caves.
        for(int y=start;y>=Math.max(minY+1,start-12);y--)if(safe.test(y))return y;
        return null;
    }
}
