package com.wanstu.cartograph.v4;

/** Camera-independent cartographic lighting for observed relief walls.
 * Both in-page and cross-page walls use the same world-facing normals. */
public final class ReliefLighting{
    private ReliefLighting(){}
    public static int wallTop(int direction){
        return switch(direction){
            case 0->220; // west, light from upper-left (northwest)
            case 1->174;
            case 2->232;
            case 3->190;
            default->throw new IllegalArgumentException("Wall direction");
        };
    }
    /** Gentle bounded vertical gradient, without altering observed height/geometry. */
    public static int wallBottom(int top,double height){
        if(top<0||top>255||!Double.isFinite(height)||height<0)throw new IllegalArgumentException("Wall light");
        return Math.max(0,top-(int)Math.round(24*height/(height+8)));
    }
}
