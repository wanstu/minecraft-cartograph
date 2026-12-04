package com.wanstu.cartograph.v4;
import java.util.*;
import com.wanstu.cartograph.v4.MarkerStore.Icon;
/** Picker groups are presentation metadata, independent from marker categories and persisted IDs. */
public final class MarkerIconCatalog {
    private MarkerIconCatalog(){}
    public enum Group {
        GENERAL(Icon.POINT,Icon.TARGET,Icon.FLAG,Icon.STAR,Icon.MAP,Icon.REGION,Icon.NORTH,Icon.BOOK,Icon.TELEPORT),
        CIVILIZATION(Icon.HOME,Icon.VILLAGE,Icon.CITY,Icon.CASTLE,Icon.WAREHOUSE,Icon.FACTORY,Icon.SHOP,Icon.TEMPLE),
        TRANSPORT(Icon.TRAIN,Icon.ROAD,Icon.BRIDGE,Icon.PORT,Icon.SHIP,Icon.PORTAL),
        RESOURCES(Icon.MINE,Icon.ORE,Icon.FARM,Icon.TREE,Icon.WATER,Icon.OIL,Icon.ENERGY),
        EXPLORATION(Icon.MOUNTAIN,Icon.CAVE,Icon.CAMP,Icon.RUINS,Icon.TREASURE,Icon.EYE),
        TASKS(Icon.DANGER,Icon.SKULL,Icon.SHIELD,Icon.QUEST,Icon.CHECK);
        private final List<Icon> icons;
        Group(Icon... icons){this.icons=List.of(icons);}
        public List<Icon> icons(){return icons;}
    }
    public static List<Icon> find(Group group,String query,java.util.function.Function<Icon,String> names,java.util.function.Function<Group,String> groupNames){
        String q=query.strip().toLowerCase(Locale.ROOT);
        List<Icon> result=new ArrayList<>();
        for(Group g:Group.values())if(group==null||group==g)for(Icon icon:g.icons())
            if(q.isEmpty()||(icon.name()+" "+names.apply(icon)+" "+g.name()+" "+groupNames.apply(g)).toLowerCase(Locale.ROOT).contains(q))result.add(icon);
        return List.copyOf(result);
    }
}
