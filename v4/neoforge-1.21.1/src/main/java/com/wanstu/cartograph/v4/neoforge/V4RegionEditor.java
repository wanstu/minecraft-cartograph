package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.*;
import com.wanstu.cartograph.v4.MarkerStore.Action;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import java.util.*;

final class V4RegionEditor extends V4AnnotationPanel{
    private final V4RegionState state;
    private final NamedRegion original;
    private final int[] bounds;
    private final RegionPolygon polygon;
    private final UUID id;
    private EditBox name,description;
    private final String draftName,draftDescription;
    private final EditBox[] coords=new EditBox[4];
    private int color;
    private static final int[] COLORS={0x8cc8ef,0xffcc55,0x76c78a,0xec7373,0xc1a1ed,0xffffff};
    private boolean waiting,deleteConfirm;
    private long receipt;
    private String error;
    V4RegionEditor(V4MapScreen parent,V4RegionState state,NamedRegion original,int x0,int z0,int x1,int z1){
        this(parent,state,original,x0,z0,x1,z1,original==null?null:original.polygon(),null,null,null);
    }
    V4RegionEditor(V4MapScreen parent,V4RegionState state,NamedRegion original,int x0,int z0,int x1,int z1,RegionPolygon polygon,String draftName,String draftDescription,Integer draftColor){
        super(parent,label(original==null?"new_region":"edit_region"),polygon==null?6:4);
        this.state=state;this.original=original;this.polygon=polygon;this.draftName=draftName;this.draftDescription=draftDescription;
        id=original==null?UUID.randomUUID():original.id();bounds=new int[]{x0,z0,x1,z1};
        color=draftColor!=null?draftColor:original==null?COLORS[0]:original.color();
    }
    private Component colorLabel(){return Component.translatable("cartograph_v4.editor.color",String.format("#%06X",color));}
    @Override void buildFields(){
        name=field(0,0,1,"name",80,name==null?(draftName!=null?draftName:original==null?"":original.name()):name.getValue());
        description=field(1,0,1,"description",512,description==null?(draftDescription!=null?draftDescription:original==null?"":original.description()):description.getValue());
        String[] labels={"x1","z1","x2","z2"};
        if(polygon==null){
            for(int i=0;i<4;i++)coords[i]=field(2+i/2,i%2,2,labels[i],12,coords[i]==null?Integer.toString(bounds[i]):coords[i].getValue());
        }
        int row=polygon==null?4:2;
        button(row,0,2,label("edit_vertices"),b->{
            try{
                RegionPolygon current=polygon;
                if(current==null){
                    var rect=NamedRegion.between(id,Integer.parseInt(coords[0].getValue()),Integer.parseInt(coords[1].getValue()),Integer.parseInt(coords[2].getValue()),Integer.parseInt(coords[3].getValue()),"draft","",color);
                    current=RegionDraft.fromRegion(rect).finish();
                }
                ((V4MapScreen)parent).editRegionBoundary(original,current,name.getValue(),description.getValue(),color,this);
                minecraft.setScreen(parent);
            }catch(IllegalArgumentException|ArithmeticException ex){error=label("invalid_region").getString();}
        });
        button(row,1,2,label("redraw_boundary"),b->{
            ((V4MapScreen)parent).redrawRegion(original,name.getValue(),description.getValue(),color,this);
            minecraft.setScreen(parent);
        });
        button(row+1,0,1,colorLabel(),b->minecraft.setScreen(new V5ColorPicker(this,((V4MapScreen)parent)::displaySettings,color,value->color=value)));
        int count=original==null?2:3;
        button(-1,0,count,label("save"),b->save());
        button(-1,1,count,label("cancel"),b->onClose());
        if(original!=null)button(-1,2,count,label(deleteConfirm?"confirm":"delete"),b->{if(waiting)return;if(!deleteConfirm){deleteConfirm=true;b.setMessage(label("confirm"));return;}submit(new NamedRegionStore.Change(Action.DELETE,id,null));});
    }
    private void save(){
        if(waiting)return;
        try{var r=polygon!=null?NamedRegion.polygon(id,polygon.points(),name.getValue(),description.getValue(),color):NamedRegion.between(id,Integer.parseInt(coords[0].getValue()),Integer.parseInt(coords[1].getValue()),Integer.parseInt(coords[2].getValue()),Integer.parseInt(coords[3].getValue()),name.getValue(),description.getValue(),color);
            submit(new NamedRegionStore.Change(Action.UPSERT,id,r));}
        catch(IllegalArgumentException e){error=label("invalid_region").getString();}
    }
    private void submit(NamedRegionStore.Change c){if(waiting)return;receipt=state.completed;if(state.change(c)){waiting=true;error=null;}else error=label("unavailable").getString();}
    @Override public void tick(){if(waiting&&receipt!=state.completed){waiting=false;if(state.success){minecraft.setScreen(returnScreen());return;}error=state.error;}}
    @Override boolean waiting(){return waiting;}
    @Override boolean hasError(){return error!=null;}
    @Override String status(){return waiting?label("saving").getString():error!=null?error:label(polygon==null?"inclusive":"polygon_hint").getString();}
}
