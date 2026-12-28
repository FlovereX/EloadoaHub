package dev.eloadoa.hub.common;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static dev.eloadoa.hub.common.HubRules.*;
import static dev.eloadoa.hub.common.HubWire.*;

public final class HubTests {
    private static int checks;
    private static void yes(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
    @FunctionalInterface interface Checked {void run()throws Exception;}
    private static void rejects(Checked checked,String message)throws Exception{
        try{checked.run();throw new AssertionError(message);}catch(IOException|IllegalArgumentException expected){checks++;}
    }
    public static void main(String[] args)throws Exception{
        // Every slot, including armor/offhand, across all world and item ownership cases.
        for(boolean managed:new boolean[]{false,true})for(int slot=0;slot<45;slot++){
            boolean reserved=managed&&Tool.at(slot).isPresent();
            yes(slotAction(managed,slot,false,false,null,false)==SlotAction.KEEP,"normal item never touched");
            yes(slotAction(managed,slot,true,false,null,false)==(reserved?SlotAction.INSTALL_TOOL:SlotAction.KEEP),"fill empty only in reserved hub slots");
            for(Tool marker:Tool.values()){
                SlotAction expected=reserved?(marker.slot()==slot?SlotAction.KEEP:SlotAction.INSTALL_TOOL):SlotAction.CLEAR_MARKED;
                yes(slotAction(managed,slot,false,true,marker.name(),true)==expected,"marked items stay canonical and never leave hub");
                yes(slotAction(managed,slot,false,true,marker.name(),false)==(reserved?SlotAction.INSTALL_TOOL:SlotAction.CLEAR_MARKED),"bad marked stacks repaired/cleared");
            }
            yes(slotAction(managed,slot,false,true,"unknown",false)==(reserved?SlotAction.INSTALL_TOOL:SlotAction.CLEAR_MARKED),"unknown marker cleanup");
        }
        for(int slot=0;slot<45;slot++){
            yes(slotAction(true,false,slot,true,false,null,false)==SlotAction.KEEP,"do not fill empty slot while player holds ordinary cursor item");
            yes(slotAction(true,false,slot,false,true,"bad",false)==SlotAction.CLEAR_MARKED,"clear bad marker without filling while cursor occupied");
        }
        yes(slotAction(true,false,0,false,true,"SELECTOR",true)==SlotAction.KEEP,"preserve correct tool while cursor occupied");
        yes(Arrays.stream(Tool.values()).map(Tool::slot).distinct().count()==6,"unique reserved slots");
        yes(Tool.read(null).isEmpty()&&Tool.read("fake").isEmpty(),"invalid tool IDs");
        int[] unlocks={0,5,10,15,20,30,40,50};
        for(Cosmetic c:Cosmetic.values()){
            yes(c.level()==unlocks[c.ordinal()],"cosmetic level");
            for(int lvl=-1;lvl<=51;lvl++)yes(c.available(lvl)==(c==Cosmetic.NONE||lvl>=c.level()&&lvl<=50),"unlock threshold / missing profile");
        }
        for(int lvl=1;lvl<=50;lvl++)yes(parseLevel(""+lvl)==lvl,"valid core level");
        for(String malformed:new String[]{null,"","0","51","90","01"," 5","5 ","%eloadoacore_level%","-1","1.0","99999999","NaN"})yes(parseLevel(malformed)==-1,"unknown core value");
        for(boolean paper:new boolean[]{true,false})for(boolean proxy:new boolean[]{true,false})for(Availability a:Availability.values())yes(allowedTransfer(paper,proxy,a)==(paper&&proxy&&a==Availability.REACHABLE),"dual transfer gate");
        for(String s:new String[]{"rtp world world","eloadoacore:profile","project","eloadoaguilds:guild"})yes(safeCommand(s),"valid command");
        for(String s:new String[]{null,""," ","/rtp","rtp\nstop","rtp\tworld"," rtp","rtp ","x".repeat(181)})yes(!safeCommand(s),"bad command rejected");
        yes(HubConfig.serverName("eloadoa").equals("eloadoa"),"server key");
        for(String s:new String[]{"","eloadoa:25565","a b","../x","x".repeat(65)})rejects(()->HubConfig.serverName(s),"reject arbitrary server key");
        UUID nonce=UUID.randomUUID();
        for(Op op:Op.values()){
            Request req=new Request(op,nonce);byte[] message=HubWire.request(req);
            yes(message.length==18&&HubWire.readRequest(message).equals(req),"request round trip");
            for(int i=0;i<message.length;i++){byte[] shortMessage=Arrays.copyOf(message,i);rejects(()->HubWire.readRequest(shortMessage),"truncated request");}
            for(int i=0;i<2;i++){byte[] bad=message.clone();bad[i]=(byte)255;rejects(()->HubWire.readRequest(bad),"bad request header");}
            rejects(()->HubWire.readRequest(Arrays.copyOf(message,message.length+1)),"trailing request data");
        }
        for(Availability a:Availability.values())for(Availability b:Availability.values())for(boolean enabled:new boolean[]{true,false}){
            Response response=new Response(nonce,new Server(a,20),new Server(b,0),enabled);
            byte[] raw=response(response);
            yes(raw.length==29&&readResponse(raw).equals(response),"status round trip");
        }
        byte[] raw=response(new Response(nonce,new Server(Availability.REACHABLE,20),new Server(Availability.UNKNOWN,0),false));
        for(int i=0;i<raw.length;i++){byte[] shortMsg=Arrays.copyOf(raw,i);rejects(()->readResponse(shortMsg),"truncated response");}
        for(int position:new int[]{0,1,18,19,23,24,28}){byte[] bad=raw.clone();bad[position]=(byte)255;rejects(()->readResponse(bad),"malformed response field");}
        rejects(()->readResponse(Arrays.copyOf(raw,raw.length+1)),"trailing response data");
        rejects(()->readRequest(raw),"response is not a client request");
        rejects(()->readResponse(request(new Request(Op.STATUS,nonce))),"request is not a response");
        // Real filesystem persistence, independent UUIDs, failed writes and corrupted-data guards.
        Path root=Files.createTempDirectory("eloadoahub-test");
        try{
            Path file=root.resolve("prefs.properties");UUID first=UUID.randomUUID(),second=UUID.randomUUID();
            Preferences prefs=new Preferences(file);
            yes(prefs.get(first).equals(Preference.defaults()),"default preference");
            Preference selected=prefs.get(first).toggle().equip(Cosmetic.PORTAL);prefs.put(first,selected);
            yes(prefs.get(first).equals(selected)&&prefs.get(second).equals(Preference.defaults()),"separate players");
            yes(new Preferences(file).get(first).equals(selected),"survives restart");
            prefs.put(second,new Preference(false,Cosmetic.CROWN));
            yes(new Preferences(file).get(second).cosmetic()==Cosmetic.CROWN,"second player persists");
            prefs.put(first,Preference.defaults());
            yes(new Preferences(file).get(first).equals(Preference.defaults()),"reset persists");
            Files.delete(file);Files.createDirectory(file);
            rejects(()->prefs.put(second,new Preference(true,Cosmetic.HEART)),"failed store");
            yes(prefs.get(second).cosmetic()==Cosmetic.CROWN,"failed write preserves memory");
            Files.delete(file);Files.writeString(file,"schema=99\n");
            byte[] original=Files.readAllBytes(file);rejects(()->new Preferences(file),"unknown schema");
            yes(Arrays.equals(original,Files.readAllBytes(file)),"corrupt bytes untouched");
            Files.writeString(file,"schema=1\n"+first+"=invalid,HEART\n");rejects(()->new Preferences(file),"malformed preference");
        }finally{try(var paths=Files.walk(root)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}}
        System.out.println("PASS: "+checks+" hub wire, slot ownership, unlocks and persistence checks.");
    }
}
