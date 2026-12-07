package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Geographic page index. Locked cells are informational only. No resource is consumed. */
final class V5BookIndexScreen extends V4ScaledScreen {
    private final V4MapBookScreen reader;
    private final int selected,count;
    private final ItemStack book;
    private List<MapBookIndexLayout.Cell> cells=List.of();
    V5BookIndexScreen(V4MapBookScreen reader,V4MapSession session,int selected,int count,ItemStack book){
        super(()->session.display,tr("index"));this.reader=reader;this.selected=selected;this.count=count;this.book=book.copy();
    }
    private static Component tr(String key,Object... args){return Component.translatable("cartograph_v4.book."+key,args);}
    @Override protected void initUi(){
        cells=MapBookIndexLayout.of(ui.width(),ui.height(),count);
        for(var cell:cells){
            var r=cell.bounds();
            var button=addRenderableWidget(V4UiButton.at(Component.literal(Integer.toString(cell.page()+1)),
                b->{reader.selectPage(cell.page());onClose();},r.x(),r.y(),r.w(),r.h()));
            button.active=cell.unlocked();
        }
        int w=Math.min(140,ui.width()-12);
        addRenderableWidget(V4UiButton.at(V4AnnotationPanel.label("cancel"),b->onClose(),(ui.width()-w)/2,ui.height()-25,w,20));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(reader);}
    @Override protected void renderUi(GuiGraphics g,int mx,int my,float partial){
        var c=V5MapChrome.current();
        var panel=new MapHudLayout.Rect(3,3,Math.max(1,ui.width()-6),Math.max(1,ui.height()-6));
        V5MapChrome.surface(g,panel,c);
        V5MapChrome.text(g,font,title.getString(),10,9,ui.width()-20,c.ink());
        V5MapChrome.text(g,font,tr("index_hint",count,MapBookPageLayout.MAX_PAGES).getString(),10,21,ui.width()-20,c.muted());
        super.renderUi(g,mx,my,partial);
        MapBookIndexLayout.Cell hovered=null;
        var ink=MapBookData.ink(book);
        for(var cell:cells){
            var r=cell.bounds();
            if(cell.unlocked()){
                g.renderOutline(r.x(),r.y(),r.w(),r.h(),c.accent());
                if(cell.page()==selected&&r.w()>4&&r.h()>4)g.renderOutline(r.x()+1,r.y()+1,r.w()-2,r.h()-2,c.accent());
            }else if(r.w()>=24&&r.h()>=24){
                // A visible lock silhouette, independent of font support, in the
                // upper corner away from the centered page number.
                int x=r.x()+r.w()-9,y=r.y()+3;
                g.renderOutline(x+1,y,4,5,c.muted());
                g.fill(x,y+3,x+6,y+8,c.muted());
                g.fill(x+2,y+5,x+4,y+7,c.paper());
            }
            if(cell.unlocked()&&r.h()>=13){
                int surveyed=Long.bitCount(ink.pageMask(cell.page())),colored=Long.bitCount(MapBookData.colorMask(book,cell.page()));
                int x=r.x()+2,y=r.y()+r.h()-3,w=Math.max(0,r.w()-4);
                g.fill(x,y,x+w,y+2,c.line());
                g.fill(x,y,x+MapUiPalette.progress(w,surveyed,64),y+2,V4UiTheme.color(MapUiPalette.Role.SURVEY));
                g.fill(x,y,x+MapUiPalette.progress(w,colored,64),y+2,c.accent());
            }
            if(r.contains(mx,my))hovered=cell;
        }
        if(hovered!=null){
            int i=hovered.page();var off=MapBookPageLayout.offset(i);
            var details=hovered.unlocked()?tr("index_detail",i+1,off.x(),off.z(),Long.bitCount(ink.pageMask(i)),Long.bitCount(MapBookData.colorMask(book,i))):tr("index_locked",i+1);
            g.renderTooltip(font,details,mx,my);
        }
    }
}
