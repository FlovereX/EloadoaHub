package dev.eloadoa.hub.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.*;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.eloadoa.hub.common.*;
import dev.eloadoa.hub.common.HubWire.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class EloadoaHubProxy {
    private static final MinecraftChannelIdentifier CHANNEL=MinecraftChannelIdentifier.from(HubWire.CHANNEL);
    private final ProxyServer proxy;private final Logger log;private final Path folder;
    private final Gate gate=new Gate();private final AtomicBoolean polling=new AtomicBoolean();
    private volatile boolean ready,transfers;
    private String hubBackend,sevenBackend;
    private record Ping(Availability state,long measured){}
    private volatile Ping hubPing=new Ping(Availability.UNKNOWN,0),sevenPing=new Ping(Availability.UNKNOWN,0);
    @Inject public EloadoaHubProxy(ProxyServer proxy,Logger log,@DataDirectory Path folder){this.proxy=proxy;this.log=log;this.folder=folder;}
    private static long now(){return System.nanoTime()/1_000_000;}
    @Subscribe public void initialize(ProxyInitializeEvent event){
        // Consume client-originated messages even if configuration is invalid.
        proxy.getChannelRegistrar().register(CHANNEL);
        try{
            Files.createDirectories(folder);Path path=folder.resolve("config.properties");
            if(!Files.exists(path))try(InputStream in=Objects.requireNonNull(getClass().getResourceAsStream("/config.properties"))){Files.copy(in,path);}
            Properties p=new Properties();try(InputStream in=Files.newInputStream(path)){p.load(in);}
            hubBackend=HubConfig.serverName(p.getProperty("hub-backend","eloadoa"));
            sevenBackend=HubConfig.serverName(p.getProperty("seven-crowns-backend","sevencrowns"));
            if(hubBackend.equalsIgnoreCase(sevenBackend))throw new IllegalArgumentException("Backend keys must differ");
            String enabled=p.getProperty("seven-crowns-transfers","false");
            if(!Set.of("true","false").contains(enabled))throw new IllegalArgumentException("Invalid transfer flag");
            transfers=Boolean.parseBoolean(enabled);
            ready=true;
            proxy.getScheduler().buildTask(this,this::poll).repeat(10,TimeUnit.SECONDS).schedule();
            log.info("EloadoaHub ready: {} / {}, Seven Crowns transfers {}",hubBackend,sevenBackend,transfers);
        }catch(IOException|RuntimeException e){log.error("EloadoaHub configuration invalid; channel disabled.",e);}
    }
    @Subscribe public void shutdown(ProxyShutdownEvent event){ready=false;gate.clear();}
    @Subscribe public void quit(DisconnectEvent event){gate.remove(event.getPlayer().getUniqueId());}
    private CompletableFuture<Ping> ping(String key){
        Optional<RegisteredServer> server=proxy.getServer(key);
        if(server.isEmpty())return CompletableFuture.completedFuture(new Ping(Availability.UNCONFIGURED,now()));
        try{return server.get().ping().orTimeout(3,TimeUnit.SECONDS).handle((result,error)->new Ping(error==null?Availability.REACHABLE:Availability.UNREACHABLE,now()));}
        catch(RuntimeException e){return CompletableFuture.completedFuture(new Ping(Availability.UNREACHABLE,now()));}
    }
    private void poll(){
        if(!ready||!polling.compareAndSet(false,true))return;
        ping(hubBackend).thenCombine(ping(sevenBackend),(hub,seven)->{
            hubPing=hub;sevenPing=seven;return null;
        }).whenComplete((ignored,error)->polling.set(false));
    }
    private Server state(String key,Ping ping){
        Optional<RegisteredServer> server=proxy.getServer(key);
        if(server.isEmpty())return new Server(Availability.UNCONFIGURED,0);
        Availability status=ping.state();
        if(status!=Availability.UNKNOWN&&now()-ping.measured()>30_000)status=Availability.UNKNOWN;
        return new Server(status,Math.min(1_000_000,server.get().getPlayersConnected().size()));
    }
    private boolean trusted(ServerConnection connection,Player p){
        return ready&&connection.getPlayer().getUniqueId().equals(p.getUniqueId())
            &&hubBackend.equalsIgnoreCase(connection.getServerInfo().getName())
            &&p.getCurrentServer().filter(connection::equals).isPresent()
            &&p.getPermissionValue("eloadoa.hub.use")!=Tristate.FALSE;
    }
    private static void message(Player p,String s){p.sendMessage(Component.text("HUB » "+s,NamedTextColor.GOLD));}
    @Subscribe public void message(PluginMessageEvent event){
        if(!CHANNEL.equals(event.getIdentifier()))return;
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if(!(event.getSource() instanceof ServerConnection connection)||!(event.getTarget() instanceof Player p)||!trusted(connection,p))return;
        try{
            Request request=HubWire.readRequest(event.getData());
            if(!gate.allow(p.getUniqueId(),request.op(),now()))return;
            if(request.op()==Op.STATUS){
                connection.sendPluginMessage(CHANNEL,HubWire.response(new Response(request.nonce(),state(hubBackend,hubPing),state(sevenBackend,sevenPing),transfers)));
                return;
            }
            if(!transfers){message(p,"Seven Crowns is not open yet.");return;}
            if(state(sevenBackend,sevenPing).availability()!=Availability.REACHABLE){message(p,"Seven Crowns is not currently reachable.");return;}
            Optional<RegisteredServer> destination=proxy.getServer(sevenBackend);
            if(destination.isEmpty()||!trusted(connection,p))return;
            // Let Velocity display the connection result and preserve its own restrictions.
            p.createConnectionRequest(destination.get()).connectWithIndication().exceptionally(error->{message(p,"Couldn't connect. Try again later.");return false;});
        }catch(IOException e){/* malformed: never relay */}
        catch(RuntimeException e){log.warn("Hub request failed",e);}
    }
}
