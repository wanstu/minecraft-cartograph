package com.wanstu.cartograph.v4;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Separate client-only theme preference; old display preference files are untouched. */
public final class MapUiThemePreference {
    private MapUiThemePreference(){}
    public static MapUiPalette.Theme read(Path path)throws IOException{
        if(!Files.exists(path))return MapUiPalette.Theme.FOREST;
        byte[] bytes;
        try(var in=Files.newInputStream(path)){bytes=in.readNBytes(65);}
        if(bytes.length>64)throw new IOException("Theme preference too long");
        try{return MapUiPalette.Theme.valueOf(new String(bytes,StandardCharsets.UTF_8).strip());}
        catch(IllegalArgumentException ex){throw new IOException("Unknown UI theme",ex);}
    }
    public static void write(Path path,MapUiPalette.Theme theme)throws IOException{
        path=path.toAbsolutePath();Files.createDirectories(path.getParent());
        Path tmp=Files.createTempFile(path.getParent(),"cartograph-theme-",".tmp");
        try{
            Files.writeString(tmp,theme.name()+"\n",StandardCharsets.UTF_8);
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
    }
}
