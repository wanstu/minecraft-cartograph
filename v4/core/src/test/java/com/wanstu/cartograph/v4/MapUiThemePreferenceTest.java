package com.wanstu.cartograph.v4;
import java.nio.file.*;
public final class MapUiThemePreferenceTest {
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    static double channel(int n){double v=n/255.;return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);}
    static double luminance(int rgb){return .2126*channel(rgb>>16&255)+.7152*channel(rgb>>8&255)+.0722*channel(rgb&255);}
    static double contrast(int a,int b){double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("cartograph-theme-test"),p=dir.resolve("theme.txt");
        try{
            check(MapUiThemePreference.read(p)==MapUiPalette.Theme.FOREST,"default");
            var t=MapUiPalette.Theme.FOREST;
            for(var theme:MapUiPalette.Theme.values()){
                check(theme==t,"cycle order");t=t.next();
                MapUiThemePreference.write(p,theme);check(MapUiThemePreference.read(p)==theme,"roundtrip");
                for(var role:MapUiPalette.Role.values())check(theme.color(role)>>>24==255,"opaque");
                for(var surface:new MapUiPalette.Role[]{MapUiPalette.Role.PANEL,MapUiPalette.Role.HEADER,MapUiPalette.Role.CONTROL,MapUiPalette.Role.HOVER,MapUiPalette.Role.SELECTED})
                    check(contrast(theme.color(MapUiPalette.Role.TEXT),theme.color(surface))>=4.5,"contrast "+theme+" "+surface);
            }
            check(t==MapUiPalette.Theme.FOREST,"cycle wraps");
            Files.writeString(p,"INVALID");
            try{MapUiThemePreference.read(p);throw new AssertionError("invalid accepted");}catch(java.io.IOException expected){}
            check(Files.readString(p).equals("INVALID"),"invalid file retained");
        }finally{Files.deleteIfExists(p);Files.deleteIfExists(dir);}
        System.out.println("PASS: three theme palettes, contrast, persisted cycle, invalid-file handling");
    }
}
