package dev.eloadoa.hub.proxy;

import java.util.UUID;
import dev.eloadoa.hub.common.HubWire.Op;

public final class GateTests {
    private static int checks;
    private static void yes(boolean value){checks++;if(!value)throw new AssertionError("Gate check "+checks);}
    public static void main(String[] args){
        Gate gate=new Gate();UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        yes(gate.allow(a,Op.STATUS,0));yes(!gate.allow(a,Op.STATUS,1999));yes(gate.allow(a,Op.STATUS,2000));
        yes(gate.allow(a,Op.CONNECT,2000));yes(!gate.allow(a,Op.CONNECT,6999));yes(gate.allow(a,Op.CONNECT,7000));
        yes(gate.allow(a,Op.STATUS,4000));yes(gate.allow(b,Op.STATUS,4000));yes(gate.allow(b,Op.CONNECT,4000));
        gate.remove(a);yes(gate.allow(a,Op.CONNECT,7001));yes(!gate.allow(b,Op.CONNECT,4001));
        gate.clear();yes(gate.allow(a,Op.CONNECT,7002));yes(gate.allow(b,Op.CONNECT,4002));
        System.out.println("PASS: "+checks+" proxy rate-limit checks.");
    }
}
