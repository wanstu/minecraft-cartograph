package com.wanstu.cartograph.v4.neoforge;
import com.wanstu.cartograph.v4.MapUiPalette;
import com.wanstu.cartograph.v4.MapUiThemePreference;
import java.nio.file.Path;

/** Client-thread theme state; never changes map terrain styling. */
final class V4UiTheme {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(V4UiTheme.class);
    private static MapUiPalette.Theme theme=MapUiPalette.Theme.FOREST;
    private static Path path;
    private V4UiTheme(){}
    static void init(Path file){
        path=file;
        try{theme=MapUiThemePreference.read(file);}
        catch(Exception ex){LOG.warn("Cartograph UI theme unreadable; using default",ex);theme=MapUiPalette.Theme.FOREST;}
    }
    static MapUiPalette.Theme current(){return theme;}
    static int color(MapUiPalette.Role role){return theme.color(role);}
    static boolean cycle(){
        var next=theme.next();
        try{MapUiThemePreference.write(path,next);theme=next;return true;}
        catch(Exception ex){LOG.warn("Cartograph UI theme save failed",ex);return false;}
    }
}
