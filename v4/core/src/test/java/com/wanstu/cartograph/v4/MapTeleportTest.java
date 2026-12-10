package com.wanstu.cartograph.v4;
import static com.wanstu.cartograph.v4.MapTeleport.*;
public final class MapTeleportTest{
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var r=new Request("minecraft:overworld",10,64,-16,Mode.SURFACE);
        check(validate(r,r.dimension(),true,-64,320)==Result.SUCCESS,"valid");
        check(validate(r,r.dimension(),false,-64,320)==Result.FORBIDDEN,"permission");
        check(validate(r,"minecraft:the_nether",true,-64,320)==Result.DIMENSION_CHANGED,"dimension");
        check(validate(new Request(r.dimension(),Integer.MIN_VALUE,64,0,Mode.EXACT),r.dimension(),true,-64,320)==Result.OUT_OF_BOUNDS,"horizontal overflow");
        check(validate(new Request(r.dimension(),0,320,0,Mode.EXACT),r.dimension(),true,-64,320)==Result.OUT_OF_BOUNDS,"headroom");
        check(landing(r,70,-64,320,y->y==67)==67,"real surface landing");
        check(landing(r,70,-64,320,y->y==20)==null,"no deep fallback");
        check(landing(r,320,-64,320,y->y==318)==318,"bounded high landing");
        var exact=new Request(r.dimension(),10,64,-16,Mode.EXACT);
        check(landing(exact,70,-64,320,y->y==64)==64,"exact");
        check(landing(exact,70,-64,320,y->y==65)==null,"exact does not move target");
        check(MapContextLayout.actions(false,true,true,false,false,false,true).contains(MapContextLayout.Action.TELEPORT),"observed target");
        check(MapContextLayout.actions(true,false,true,false,false,false,true).contains(MapContextLayout.Action.TELEPORT),"marker target");
        check(!MapContextLayout.actions(false,false,true,true,false,false,true).contains(MapContextLayout.Action.TELEPORT),"unobserved point");
        check(!MapContextLayout.actions(true,true,true,true,false,false,false).contains(MapContextLayout.Action.TELEPORT),"unavailable context");
        check(footprint(8,8).size()==1,"interior footprint");
        check(footprint(15,15).size()==4,"positive corner footprint");
        check(footprint(-16,-16).size()==4,"negative corner footprint");
        check(footprint(15,8).size()==2,"positive edge footprint");
        check(footprint(-1,8).size()==2,"negative edge footprint");
        check(footprint(15,15).contains(new Chunk(1,1)),"positive chunk key");
        check(footprint(-16,-16).contains(new Chunk(-2,-2)),"negative chunk key");
        check(!expired(100,100+SERVER_TIMEOUT_NANOS-1,SERVER_TIMEOUT_NANOS),"before server timeout");
        check(expired(100,100+SERVER_TIMEOUT_NANOS,SERVER_TIMEOUT_NANOS),"server timeout boundary");
        check(expired(Long.MAX_VALUE-10,Long.MIN_VALUE+10,21),"monotonic wrap");
        check(CLIENT_TIMEOUT_NANOS>SERVER_TIMEOUT_NANOS&&CANCEL_WAIT_NANOS>0,"client timeout ordering");
        check(Result.FAILED.ordinal()==8&&Result.CANCELLED.ordinal()==9&&Result.TIMEOUT.ordinal()==10,"append result ordinals");
        System.out.println("PASS: teleport permission/dimension/bounds, bounded safe landing, exact mode, chunk footprints, context gating and timeout policy");
    }
}
