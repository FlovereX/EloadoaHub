package dev.eloadoa.hub.proxy;

import dev.eloadoa.hub.common.HubWire.Op;
import java.util.*;

/** Owns rate limiting for the two fixed request types. All access synchronized. */
final class Gate {
    private final Map<UUID,Long> status=new HashMap<>(),transfer=new HashMap<>();
    synchronized boolean allow(UUID player,Op op,long now){
        Map<UUID,Long> times=op==Op.STATUS?status:transfer;
        long delay=op==Op.STATUS?2000:5000;
        Long last=times.get(player);
        if(last!=null&&now-last<delay)return false;
        times.put(player,now);return true;
    }
    synchronized void remove(UUID player){status.remove(player);transfer.remove(player);}
    synchronized void clear(){status.clear();transfer.clear();}
}
