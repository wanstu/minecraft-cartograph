package com.wanstu.cartograph.v4;

/** Common list geometry; even the last row must clear the footer. */
public record MapManagerLayout(int top,int stride,int rows,int footer) {
    public enum Kind { MARKERS, REGIONS, CATEGORIES }
    public static final int MIN_WIDTH=320,MIN_HEIGHT=180,ROW_HEIGHT=20;
    public static MapManagerLayout of(Kind kind,int height){
        int top=switch(kind){case MARKERS->100;case REGIONS->74;case CATEGORIES->97;};
        int stride=kind==Kind.CATEGORIES?22:24;
        int footer=height-switch(kind){case MARKERS->48;case REGIONS->46;case CATEGORIES->39;};
        int available=footer-top-4;
        if(available<ROW_HEIGHT)throw new IllegalArgumentException("Manager viewport too short");
        return new MapManagerLayout(top,stride,Math.min(8,1+(available-ROW_HEIGHT)/stride),footer);
    }
    public int rowY(int index){if(index<0||index>=rows)throw new IndexOutOfBoundsException(index);return top+index*stride;}
}
