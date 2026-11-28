package com.wanstu.cartograph.v4;

/** Player heading is a horizontal world direction projected into screen space.
 * Minecraft yaw zero points south (+Z); positive yaw turns toward west (-X).
 * The glyph remains rigid, regardless of tilt or map zoom.
 */
public final class PlayerHeading {
    public static final int SIZE=20,RESERVE=12;
    // At global overview scales keep the actual location transparent so a
    // small explored area is not hidden under the normal solid arrow.
    public static final int OVERVIEW_RADIUS=8,OVERVIEW_ARROW_SIZE=12,OVERVIEW_ARROW_RESERVE=8,OVERVIEW_ARROW_OFFSET=24;
    private PlayerHeading(){}
    public record Direction(double x,double y){}
    public static Direction direction(MapCamera camera,double playerYaw){
        if(!Double.isFinite(playerYaw))throw new IllegalArgumentException("Player yaw");
        double relative=Math.toRadians((camera.yawDegrees()-playerYaw)%360);
        double x=Math.sin(relative),y=Math.cos(relative)*Math.sin(Math.toRadians(camera.elevationDegrees()));
        double length=Math.hypot(x,y);
        return new Direction(x/length,y/length);
    }
}
