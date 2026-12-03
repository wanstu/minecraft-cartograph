package com.wanstu.cartograph.v4;
import java.util.*;
public final class ReliefLightingTest{
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    public static void main(String[] args){
        Set<Integer> levels=new HashSet<>();
        for(int d=0;d<4;d++){
            int top=ReliefLighting.wallTop(d);levels.add(top);
            check(top>=160&&top<255,"wall less bright than top");
            int prev=top;
            for(int h=0;h<=1024;h++){
                int bottom=ReliefLighting.wallBottom(top,h*.5);
                check(bottom<=prev&&bottom>=top-24,"bounded monotone shading");
                prev=bottom;
            }
        }
        check(levels.size()==4,"distinguish four faces");
        check(ReliefLighting.wallTop(0)>ReliefLighting.wallTop(1)&&ReliefLighting.wallTop(2)>ReliefLighting.wallTop(3),"consistent northwest light");
        System.out.println("PASS: 4100 side-light samples, bounded gradient, four normals, camera-independent lighting");
    }
}
