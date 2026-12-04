package com.wanstu.cartograph.v4;

/** Bounded manager pagination; only the current page needs widgets. */
public record MapManagerPage(int page,int pages,int from,int to,int total) {
    public static MapManagerPage of(int requested,int rows,int total){
        if(rows<1||total<0)throw new IllegalArgumentException("Page bounds");
        int pages=Math.max(1,total/rows+(total%rows==0?0:1));
        int page=Math.max(0,Math.min(requested,pages-1));
        int from=page*rows;
        return new MapManagerPage(page,pages,from,from+Math.min(rows,total-from),total);
    }
    public boolean previous(){return page>0;}
    public boolean next(){return page+1<pages;}
}
