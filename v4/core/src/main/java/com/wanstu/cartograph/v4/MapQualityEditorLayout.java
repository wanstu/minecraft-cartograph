package com.wanstu.cartograph.v4;

/** Compact two-column advanced resolution grid; each value retains its reset control. */
public final class MapQualityEditorLayout {
    private MapQualityEditorLayout(){}
    public record Cell(int row,int column){}
    public static Cell cell(int lod){
        java.util.Objects.checkIndex(lod,MapRenderQuality.LEVELS);
        return new Cell(4+lod/2,2*(lod%2));
    }
    public static int resetRow(boolean advanced){return advanced?4+(MapRenderQuality.LEVELS+1)/2:4;}
    public static int rows(boolean advanced){return resetRow(advanced)+1;}
}
