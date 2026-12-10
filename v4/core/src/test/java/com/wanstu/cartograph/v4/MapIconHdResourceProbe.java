package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.io.ByteArrayOutputStream;
import java.util.*;

/** Regenerate and verify both style banks of the three physical-resolution tiers. */
public final class MapIconHdResourceProbe {
    public static void main(String[] args)throws Exception{
        if(args.length<1||args.length>2||args.length==2&&!args[1].equals("--write"))throw new IllegalArgumentException("mask path [--write]");
        var out=new ByteArrayOutputStream();
        for(int edge:new int[]{16,32,64}){
            var distinct=new HashSet<String>();
            for(var icon:MapIcons.Icon.values())for(boolean hand:new boolean[]{false,true}){
                byte[] a=MapIcons.raster(icon,hand,edge);
                if(a.length!=edge*edge)throw new AssertionError("extent");
                int clear=0,visible=0,partial=0;
                for(byte p:a){int alpha=p&255;if(alpha==0)clear++;else visible++;if(alpha>0&&alpha<255)partial++;}
                if(clear<edge*edge/4||visible<edge*edge/32||partial==0)throw new AssertionError("shape "+icon+" "+edge);
                if(!hand&&!distinct.add(Base64.getEncoder().encodeToString(a)))throw new AssertionError("duplicate "+icon);
                out.write(a);
            }
            System.out.println("PASS tier "+edge+": "+distinct.size()+" unique normal icons and hand bank");
        }
        var p=Path.of(args[0]);byte[] bytes=out.toByteArray();
        if(args.length==2){Files.createDirectories(p.toAbsolutePath().getParent());Files.write(p,bytes);}
        if(!Arrays.equals(bytes,Files.readAllBytes(p)))throw new AssertionError("HD resource differs");
        System.out.println("PASS bundled HD resource "+bytes.length+" bytes");
    }
}
