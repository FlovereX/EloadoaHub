package dev.eloadoa.hub.common;

import java.io.*;
import java.util.*;

/** Fixed-size protocol: never accepts player IDs, arbitrary destinations or commands. */
public final class HubWire {
    public static final String CHANNEL="eloadoa:hub";
    private static final int VERSION=1, REQUEST_SIZE=18, RESPONSE_SIZE=29;
    public enum Op { STATUS, CONNECT }
    public enum Availability { UNKNOWN, REACHABLE, UNREACHABLE, UNCONFIGURED }
    public record Request(Op op,UUID nonce){
        public Request{Objects.requireNonNull(op);Objects.requireNonNull(nonce);}
    }
    public record Server(Availability availability,int players){
        public Server{Objects.requireNonNull(availability);if(players<0||players>1_000_000)throw new IllegalArgumentException("player count");}
        public static Server unknown(){return new Server(Availability.UNKNOWN,0);}
    }
    public record Response(UUID nonce,Server eloadoa,Server sevenCrowns,boolean transfersEnabled){
        public Response{Objects.requireNonNull(nonce);Objects.requireNonNull(eloadoa);Objects.requireNonNull(sevenCrowns);}
    }
    private HubWire(){}
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    private interface Write {void to(DataOutputStream out)throws IOException;}
    private static byte[] write(Write writer){
        try{var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){out.writeByte(VERSION);writer.to(out);}return bytes.toByteArray();}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static DataInputStream read(byte[] data,int size)throws IOException{
        if(data==null||data.length!=size)throw new IOException("Invalid size");
        var in=new DataInputStream(new ByteArrayInputStream(data));
        if(in.readUnsignedByte()!=VERSION)throw new IOException("Invalid version");
        return in;
    }
    public static byte[] request(Request request){return write(out->{out.writeByte(request.op().ordinal());uuid(out,request.nonce());});}
    public static Request readRequest(byte[] data)throws IOException{
        try(var in=read(data,REQUEST_SIZE)){
            int op=in.readUnsignedByte();
            if(op>=Op.values().length)throw new IOException("Invalid operation");
            return new Request(Op.values()[op],uuid(in));
        }
    }
    private static void server(DataOutputStream out,Server value)throws IOException{out.writeByte(value.availability().ordinal());out.writeInt(value.players());}
    private static Server server(DataInputStream in)throws IOException{
        int state=in.readUnsignedByte(),count=in.readInt();
        if(state>=Availability.values().length||count<0||count>1_000_000)throw new IOException("Invalid server");
        return new Server(Availability.values()[state],count);
    }
    public static byte[] response(Response response){return write(out->{out.writeByte(20);uuid(out,response.nonce());server(out,response.eloadoa());server(out,response.sevenCrowns());out.writeBoolean(response.transfersEnabled());});}
    public static Response readResponse(byte[] data)throws IOException{
        try(var in=read(data,RESPONSE_SIZE)){
            if(in.readUnsignedByte()!=20)throw new IOException("Not a response");
            UUID nonce=uuid(in);Server eloadoa=server(in),seven=server(in);
            int enabled=in.readUnsignedByte();if(enabled>1)throw new IOException("Invalid transfer flag");
            return new Response(nonce,eloadoa,seven,enabled==1);
        }
    }
}
