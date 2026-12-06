package com.wanstu.cartograph.v4;
import java.util.*;

/** Geographic atlas index, independent of page ownership or resource spending. */
public final class MapBookIndexLayout {
    public record Cell(int page,MapHudLayout.Rect bounds,boolean unlocked){}
    private MapBookIndexLayout(){}
    public static List<Cell> of(int width,int height,int pages){
        if(width<1||height<1)throw new IllegalArgumentException("Viewport");
        int cell=Math.min(38,Math.min((width-12)/5,(height-64)/6));
        if(cell<8)return List.of();
        int left=(width-cell*5)/2,top=31+(height-64-cell*6)/2;
        var out=new ArrayList<Cell>(MapBookPageLayout.MAX_PAGES);
        for(int i=0;i<MapBookPageLayout.MAX_PAGES;i++){
            var o=MapBookPageLayout.offset(i);
            out.add(new Cell(i,new MapHudLayout.Rect(left+(o.x()+2)*cell,top+(o.z()+2)*cell,cell-2,cell-2),i<MapBookPageLayout.clampPages(pages)));
        }
        return List.copyOf(out);
    }
}
