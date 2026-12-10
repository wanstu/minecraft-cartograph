package com.wanstu.cartograph.v4;

public final class MapManagerLayoutTest {
    public static void main(String[] args){
        var s=new MapDisplaySettings();int n=0;
        for(double scale:new double[]{1,1.25,1.5,2,3,4,8,20})
            for(int w:new int[]{80,160,240,320,480,640,1920})
                for(int h:new int[]{80,120,160,180,240,360,1080})
                    for(var kind:MapManagerLayout.Kind.values()){
                        s.ui(scale);
                        var ui=MapDisplaySettings.Ui.fit(s,w,h,MapManagerLayout.MIN_WIDTH,MapManagerLayout.MIN_HEIGHT);
                        if(ui.scale()>scale+1e-8||ui.width()*ui.scale()>w+1e-7||ui.height()*ui.scale()>h+1e-7||s.ui()!=scale)throw new AssertionError("Fit");
                        var l=MapManagerLayout.of(kind,ui.height());
                        if(l.rows()<1||l.rows()>8||l.rowY(l.rows()-1)+MapManagerLayout.ROW_HEIGHT+4>l.footer())throw new AssertionError("Footer collision");
                        for(int total:new int[]{0,1,8,9,100})for(int page:new int[]{0,1,100}){
                            var p=MapManagerPage.of(page,l.rows(),total);
                            if(p.to()-p.from()>l.rows()||p.to()>total||p.from()>p.to())throw new AssertionError("Pagination");
                        }
                        n++;
                    }
        System.out.println("PASS "+n+" manager viewport/scale/layout combinations");
    }
}
