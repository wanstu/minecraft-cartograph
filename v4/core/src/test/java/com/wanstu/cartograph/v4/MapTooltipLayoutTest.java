package com.wanstu.cartograph.v4;

public final class MapTooltipLayoutTest {
    public static void main(String[] args){
        int cases=0;
        for(int w:new int[]{32,80,160,240,320,640,1280})
            for(int h:new int[]{32,80,120,180,240,360,720})
                for(int x:new int[]{0,w/2,w-1})
                    for(int y:new int[]{0,h/2,h-1})
                        for(int text:new int[]{8,Math.max(8,MapTooltipLayout.textWidth(w)/2),MapTooltipLayout.textWidth(w)})
                            for(int lines:new int[]{1,Math.max(1,MapTooltipLayout.maxLines(h))}){
                                var r=MapTooltipLayout.place(w,h,x,y,text,lines);
                                if(r.x()<3||r.y()<3||r.x()+r.w()>w-3||r.y()+r.h()>h-3||r.w()<text||r.h()<lines*11)
                                    throw new AssertionError("Tooltip bounds "+r+" viewport "+w+"x"+h);
                                cases++;
                            }
        System.out.println("PASS "+cases+" logical tooltip positions across viewport sizes");
    }
}
