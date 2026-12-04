package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.MapHudLayout.Rect;

/** Shared geometry for rendering and hit testing of the draft action strip. */
public final class RegionDraftControls {
    public enum Action { UNDO, FINISH, CANCEL }
    public record Button(Action action,Rect bounds){}
    private RegionDraftControls(){}
    public static List<Button> layout(int width,int height,MapHudLayout hud){
        int total=Math.min(246,width-76);
        if(total<114||height<82)return List.of();
        int y=Math.min(height-44,hud.status().y()-26),x=(width-total)/2;
        if(y<0)return List.of();
        var strip=new Rect(x,y,total,22);
        if(hud.header().intersects(strip)||hud.status().intersects(strip)||hud.debug().intersects(strip)||
            hud.controls().stream().anyMatch(c->c.bounds().intersects(strip)))return List.of();
        var buttons=new ArrayList<Button>(3);
        for(int i=0;i<3;i++){
            int l=x+i*total/3,r=x+(i+1)*total/3;
            buttons.add(new Button(Action.values()[i],new Rect(l,y,r-l-2,22)));
        }
        return List.copyOf(buttons);
    }
    public static Action at(List<Button> buttons,double x,double y){
        for(var b:buttons)if(b.bounds().contains(x,y))return b.action();
        return null;
    }
}
