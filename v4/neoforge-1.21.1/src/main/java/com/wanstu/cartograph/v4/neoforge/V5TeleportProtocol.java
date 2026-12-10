package com.wanstu.cartograph.v4.neoforge;

import com.wanstu.cartograph.v4.MapTeleport;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Small request/ack protocol. The server always derives the player and dimension itself. */
final class V5TeleportProtocol {
    private static final String MOD="cartograph_v4_dev";
    private V5TeleportProtocol(){}
    record Request(int requestId,String dimension,int x,int y,int z,MapTeleport.Mode mode) implements CustomPacketPayload {
        static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(MOD,"teleport_request"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (buf,v)->{buf.writeVarInt(v.requestId);buf.writeUtf(v.dimension,128);buf.writeInt(v.x);buf.writeInt(v.y);buf.writeInt(v.z);buf.writeByte(v.mode.ordinal());},
            buf->{int id=buf.readVarInt();String dimension=buf.readUtf(128);int x=buf.readInt(),y=buf.readInt(),z=buf.readInt(),mode=buf.readUnsignedByte();
                if(id<=0||dimension.isBlank()||mode>=MapTeleport.Mode.values().length)throw new IllegalArgumentException("Invalid teleport request");
                return new Request(id,dimension,x,y,z,MapTeleport.Mode.values()[mode]);});
        Request{if(requestId<=0||dimension==null||dimension.isBlank()||dimension.length()>128||mode==null)throw new IllegalArgumentException("Invalid teleport request");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    record Cancel(int requestId) implements CustomPacketPayload {
        static final Type<Cancel> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(MOD,"teleport_cancel"));
        static final StreamCodec<RegistryFriendlyByteBuf,Cancel> CODEC=StreamCodec.of(
            (buf,v)->buf.writeVarInt(v.requestId),buf->new Cancel(buf.readVarInt()));
        Cancel{if(requestId<=0)throw new IllegalArgumentException("Invalid teleport cancel");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    record Reply(int requestId,MapTeleport.Result result) implements CustomPacketPayload {
        static final Type<Reply> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(MOD,"teleport_result"));
        static final StreamCodec<RegistryFriendlyByteBuf,Reply> CODEC=StreamCodec.of(
            (buf,v)->{buf.writeVarInt(v.requestId);buf.writeByte(v.result.ordinal());},
            buf->{int id=buf.readVarInt(),result=buf.readUnsignedByte();if(id<=0||result>=MapTeleport.Result.values().length)throw new IllegalArgumentException("Invalid teleport reply");return new Reply(id,MapTeleport.Result.values()[result]);});
        Reply{if(requestId<=0||result==null)throw new IllegalArgumentException("Invalid teleport reply");}
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
}
