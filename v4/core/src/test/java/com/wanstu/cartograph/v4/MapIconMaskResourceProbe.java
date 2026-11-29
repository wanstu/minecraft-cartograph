package com.wanstu.cartograph.v4;

import java.nio.file.*;
import java.util.Arrays;

/** Generate/verify the packaged masks from the canonical vector implementation.
 * Run without --write in QA; regenerate explicitly after changing MapIcons. */
public final class MapIconMaskResourceProbe{
    public static void main(String[] args)throws Exception{
        if(args.length<1||args.length>2||args.length==2&&!args[1].equals("--write"))
            throw new IllegalArgumentException("Usage: mask-path [--write]");
        var path=Path.of(args[0]);
        int edge=MapIcons.SIZE,n=edge*edge;
        byte[] expected=new byte[MapIcons.Icon.values().length*n];
        for(var icon:MapIcons.Icon.values())
            System.arraycopy(MapIcons.raster(icon),0,expected,icon.ordinal()*n,n);
        if(args.length==2){Files.createDirectories(path.toAbsolutePath().getParent());Files.write(path,expected);}
        if(!Arrays.equals(expected,Files.readAllBytes(path)))throw new AssertionError("Bundled icon masks differ from canonical vectors");
        System.out.println("PASS: "+MapIcons.Icon.values().length+" icons, "+expected.length+" alpha bytes exact");
    }
}
