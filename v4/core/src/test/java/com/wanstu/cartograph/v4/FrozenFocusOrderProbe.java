package com.wanstu.cartograph.v4;

import java.nio.file.Path;
import java.util.*;
import com.wanstu.cartograph.v4.ActiveChunkScheduler.Position;

/** Compare broad viewport candidate ordering against a frozen real region directory.
 * Reports ordinal ranks rather than elapsed time; never opens geography for writes. */
public final class FrozenFocusOrderProbe {
    public static void main(String[] args)throws Exception {
        if(args.length!=1)throw new IllegalArgumentException("Frozen region directory required");
        var region=Path.of(args[0]).toRealPath();
        var focus=new ArchiveFocus(6,2,-128,-128,127,127);
        var targets=List.of(new Position(2,1),new Position(3,1),new Position(4,1),
            new Position(4,2),new Position(5,2),new Position(6,2),new Position(7,3));
        var order=new LinkedHashSet<Position>();
        try(var cursor=new ArchiveFocus.Cursor(focus,region)){
            for(int i=0;!cursor.exhausted();i++){
                if(i>=10000)throw new IllegalStateException("Cursor did not terminate");
                for(var p:cursor.next(128))if(!order.add(p))throw new IllegalStateException("Duplicate "+p);
            }
        }
        var ranks=new HashMap<Position,Integer>();int rank=0;
        for(var p:order)ranks.put(p,++rank);
        var sorted=new ArrayList<>(order);
        sorted.sort(Comparator.comparingInt(Position::x).thenComparingInt(Position::z));
        var digest=java.security.MessageDigest.getInstance("SHA-256");
        for(var p:sorted)digest.update((p.x()+","+p.z()+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        System.out.println("candidates="+order.size()+" coordinateSetSha256="+HexFormat.of().formatHex(digest.digest()));
        System.out.println("first="+order.iterator().next());
        for(var p:targets){
            if(!ranks.containsKey(p))throw new IllegalStateException("Missing target "+p);
            System.out.println(p+" rank="+ranks.get(p));
        }
    }
}
