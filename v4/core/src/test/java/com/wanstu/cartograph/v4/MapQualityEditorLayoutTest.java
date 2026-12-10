package com.wanstu.cartograph.v4;

import java.util.HashSet;

/** Every LOD stays independently accessible; the compact panel scrolls without footer collisions. */
public final class MapQualityEditorLayoutTest {
    public static void main(String[] args){
        var occupied=new HashSet<String>();
        for(int l=0;l<MapRenderQuality.LEVELS;l++){
            var c=MapQualityEditorLayout.cell(l);
            if(c.row()<4||c.row()>=MapQualityEditorLayout.resetRow(true)||c.column()<0||c.column()+1>=4)throw new AssertionError("grid bounds");
            if(!occupied.add(c.row()+":"+c.column())||!occupied.add(c.row()+":"+(c.column()+1)))throw new AssertionError("overlap");
        }
        if(occupied.size()!=MapRenderQuality.LEVELS*2||MapQualityEditorLayout.rows(false)!=5||MapQualityEditorLayout.rows(true)!=11)throw new AssertionError("row count");
        int tested=0;
        for(boolean advanced:new boolean[]{false,true})for(int w:new int[]{80,160,240,320,640})for(int h:new int[]{80,120,180,240,360,720}){
            int rows=MapQualityEditorLayout.rows(advanced);
            for(int first=0;first<rows;first++){
                var e=MapContextLayout.editor(w,h,0,0,rows,first);
                if(e.first()<0||e.first()+e.rows()>rows||e.bounds().w()>w||e.bounds().h()>h)throw new AssertionError("scroll viewport");
                for(int i=0;i<e.rows();i++){
                    var r=e.row(i);
                    if(r.y()+r.h()>e.bounds().y()+e.bounds().h()-e.footer())throw new AssertionError("footer collision");
                }
                tested++;
            }
        }
        System.out.println("PASS "+tested+" compact/advanced scroll layouts; all 11 values and resets independently accessible");
    }
}
