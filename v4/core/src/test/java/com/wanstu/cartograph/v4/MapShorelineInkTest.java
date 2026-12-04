package com.wanstu.cartograph.v4;
import java.util.*;
public final class MapShorelineInkTest{
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        int count=0;
        for(int i=0;i<=32;i++)for(int start=0;start<32;start++)for(int end=start+1;end<=32;end++){
            for(var run:List.of(new MapShorelines.Run(i,start,i,end),new MapShorelines.Run(start,i,end,i))){
                int[] n={0};
                MapShorelineInk.emit(run,(x,z,a)->{
                    check(a==0||a==105,"bounded alpha");
                    if(run.x0()==run.x1())check(Math.abs(x-iFinal(run))<=MapShorelineInk.HALF_WIDTH+1e-9&&z>=run.z0()&&z<=run.z1(),"vertical bank within observed cells");
                    else check(Math.abs(z-run.z0())<=MapShorelineInk.HALF_WIDTH+1e-9&&x>=run.x0()&&x<=run.x1(),"horizontal bank within observed cells");
                    n[0]++;
                });
                check(n[0]==8,"two quads per run");count++;
            }
        }
        var signatures=new HashSet<List<Integer>>();
        for(var style:java.util.Arrays.stream(MapRaster.Style.values()).filter(MapRaster.Style::worldTheme).toList()){
            check(signatures.add(List.of(MapViewOptions.themeSwatch(style,0),MapViewOptions.themeSwatch(style,1),MapViewOptions.themeSwatch(style,2))),"five unique swatches");
            check((MapThemeInk.labelBackground(style)>>>24)>=0x98,"label contrast");
            check(style.ordinal()<2?MapThemeInk.shoreColor(style)==0:MapThemeInk.shoreColor(style)!=0,"hand-only ink");
        }
        System.out.println("PASS: "+count+" exact bank runs, bounded 8 vertices, five unique menu swatches and theme inks");
    }
    static int iFinal(MapShorelines.Run r){return r.x0();}
}
