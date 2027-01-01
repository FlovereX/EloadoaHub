package dev.eloadoa.hub.paper;

import dev.eloadoa.hub.common.*;
import dev.eloadoa.hub.common.HubWire.*;
import dev.eloadoa.hub.common.HubWire.Server;
import dev.eloadoa.hub.common.HubRules.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class EloadoaHubPaper extends JavaPlugin implements Listener,CommandExecutor,TabCompleter,PluginMessageListener {
    private static final String USE="eloadoa.hub.use",ADMIN="eloadoa.hub.admin",BYPASS="eloadoa.hub.bypass";
    private static final TextColor GOLD=TextColor.color(0xE9B75B),PURPLE=TextColor.color(0xB18DF4);
    private static final NamedTextColor GREEN=NamedTextColor.GREEN,GRAY=NamedTextColor.GRAY,RED=NamedTextColor.RED;
    private NamespacedKey marker;
    private String hubWorld;
    private String eloadoaCommand,profileCommand,foremanCommand,guildCommand;
    private boolean hotbar,protection,cosmetics,sevenEnabled,initialized;
    private double voidY;
    private Preferences preferences;
    private final Map<UUID,Long> actions=new HashMap<>(),rescueAttempts=new HashMap<>();
    private final Map<UUID,Boolean> visibilityApplied=new HashMap<>();
    private record Pending(UUID nonce,long sent){}
    private final Map<UUID,Pending> pending=new HashMap<>();
    private final Map<UUID,Long> statusRequests=new HashMap<>();
    private Response status;
    private long statusAt;
    private org.bukkit.configuration.file.FileConfiguration settings;
    private boolean configBroken;
    /** Checked once at startup, so a broken file can neither be used nor written back. */
    @Override public org.bukkit.configuration.file.FileConfiguration getConfig(){return settings!=null?settings:super.getConfig();}
    private static long now(){return System.nanoTime()/1_000_000;}
    @Override public void onEnable(){
        SafeConfig.Loaded checked=SafeConfig.load(this);
        settings=checked.settings();configBroken=!checked.valid();
        // Switching off would leave the hub unprotected, so keep running on built-in settings.
        if(configBroken)getLogger().severe("config.yml has a mistake and was left unchanged: "+checked.problem()+". Built-in hub settings are used until you fix the file and restart.");
        try{
            hubWorld=getConfig().getString("hub-world","hub");
            if(hubWorld==null||hubWorld.isBlank())throw new IllegalArgumentException("hub-world must not be empty");
            hotbar=getConfig().getBoolean("hotbar.enabled",true);
            protection=getConfig().getBoolean("protection.enabled",true);
            cosmetics=getConfig().getBoolean("cosmetics.enabled",true);
            sevenEnabled=getConfig().getBoolean("seven-crowns.enabled",false);
            voidY=getConfig().getDouble("protection.void-y",0);
            if(!Double.isFinite(voidY)||voidY< -2048||voidY>2048)throw new IllegalArgumentException("Invalid void threshold");
            eloadoaCommand=command("eloadoa");profileCommand=command("profile");foremanCommand=command("foreman");guildCommand=command("guilds");
            preferences=new Preferences(getDataFolder().toPath().resolve("preferences.properties"));
        }catch(IOException|RuntimeException e){getLogger().log(Level.SEVERE,"Hub configuration or preferences invalid; leaving existing data intact.",e);getServer().getPluginManager().disablePlugin(this);return;}
        marker=new NamespacedKey(this,"hotbar-tool");
        getServer().getPluginManager().registerEvents(this,this);
        var cmd=Objects.requireNonNull(getCommand("ehub"));cmd.setExecutor(this);cmd.setTabCompleter(this);
        getServer().getMessenger().registerOutgoingPluginChannel(this,HubWire.CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this,HubWire.CHANNEL,this);
        initialized=true;
        getServer().getScheduler().runTaskTimer(this,this::tick,20L,20L);
        for(Player p:Bukkit.getOnlinePlayers())afterArrival(p);
        getLogger().info("EloadoaHub enabled in world '"+hubWorld+"'; Seven Crowns selector "+(sevenEnabled?"enabled":"paused")+".");
        if(Bukkit.getWorld(hubWorld)==null)getLogger().warning("Hub world not loaded yet; hub tools remain inactive until it loads.");
    }
    private String command(String key){
        String value=getConfig().getString("commands."+key);
        if(!HubRules.safeCommand(value))throw new IllegalArgumentException("Invalid player command: "+key);
        return value;
    }
    @Override public void onDisable(){
        if(!initialized)return;
        for(Player p:Bukkit.getOnlinePlayers()){
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)p.closeInventory();
            syncInventory(p,false);
            for(Player other:Bukkit.getOnlinePlayers())if(p!=other)p.showPlayer(this,other);
        }
        pending.clear();statusRequests.clear();actions.clear();rescueAttempts.clear();visibilityApplied.clear();status=null;
        getServer().getMessenger().unregisterIncomingPluginChannel(this);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
        initialized=false;
    }
    private boolean inHub(Player p){return p.getWorld().getName().equals(hubWorld);}
    private boolean bypass(Player p){return p.hasPermission(BYPASS)||p.getGameMode()==GameMode.CREATIVE||p.getGameMode()==GameMode.SPECTATOR;}
    private boolean protectedHub(Player p){return protection&&inHub(p)&&!bypass(p);}
    private boolean eligible(Player p){return inHub(p)&&!bypass(p)&&p.hasPermission(USE)&&!p.isDead();}
    private boolean managed(Player p){return hotbar&&eligible(p);}
    private static Component c(String text,TextColor color){return Component.text(text,color).decoration(TextDecoration.ITALIC,false);}
    private static void msg(Player player,String text,TextColor color){player.sendMessage(c("HUB",GOLD).decorate(TextDecoration.BOLD).append(c(" » ",NamedTextColor.DARK_GRAY)).append(c(text,color)));}
    private static ItemStack item(Material mat,String title,TextColor color,String... lore){
        ItemStack stack=new ItemStack(mat);ItemMeta meta=stack.getItemMeta();
        meta.displayName(c(title,color).decorate(TextDecoration.BOLD));
        meta.lore(Arrays.stream(lore).map(s->c(s,GRAY)).toList());stack.setItemMeta(meta);return stack;
    }
    private static Material material(Tool tool){return switch(tool){
        case SELECTOR->Material.COMPASS;case PROFILE->Material.PLAYER_HEAD;case FOREMAN->Material.NETHER_STAR;
        case GUILDS->Material.EMERALD;case VISIBILITY->Material.BLAZE_POWDER;case COSMETICS->Material.ENDER_CHEST;
    };}
    private ItemStack tool(Player p,Tool tool){
        String name=switch(tool){case SELECTOR->"Server selector";case PROFILE->"Network profile";case FOREMAN->"Community Foreman";case GUILDS->"Guild dashboard";case VISIBILITY->"Player visibility";case COSMETICS->"Hub cosmetics";};
        String detail=tool==Tool.VISIBILITY?(preferences.get(p.getUniqueId()).hidePlayers()?"Players hidden":"Players visible"):"Right-click to open";
        ItemStack stack=item(material(tool),name,tool==Tool.SELECTOR?GOLD:PURPLE,detail,"Hub tool • stays in the hub");
        ItemMeta meta=stack.getItemMeta();
        meta.getPersistentDataContainer().set(marker,PersistentDataType.STRING,tool.name());
        if(tool==Tool.PROFILE&&meta instanceof SkullMeta skull){
            var profile=p.getPlayerProfile();
            if(profile.hasTextures())skull.setPlayerProfile(profile);
        }
        stack.setItemMeta(meta);return stack;
    }
    private boolean marked(ItemStack stack){
        return stack!=null&&stack.hasItemMeta()&&stack.getItemMeta().getPersistentDataContainer().has(marker);
    }
    private String tag(ItemStack stack){
        return stack!=null&&stack.hasItemMeta()&&stack.getItemMeta().getPersistentDataContainer().has(marker,PersistentDataType.STRING)?stack.getItemMeta().getPersistentDataContainer().get(marker,PersistentDataType.STRING):null;
    }
    private static boolean empty(ItemStack stack){return stack==null||stack.getType().isAir()||stack.getAmount()<=0;}
    /**
     * No snapshot/restore or inventory clear. Only PDC-marked objects belonging to this plugin
     * are removed. Multiverse remains the owner of normal inventory switching.
     */
    private void syncInventory(Player p,boolean manage){
        PlayerInventory inventory=p.getInventory();
        ItemStack cursor=p.getItemOnCursor();
        boolean fillAllowed=empty(cursor)||marked(cursor);
        for(int i=0;i<inventory.getSize();i++){
            ItemStack stack=inventory.getItem(i);
            boolean owned=marked(stack);
            Tool desired=manage?Tool.at(i).orElse(null):null;
            boolean correct=desired!=null&&stack!=null&&stack.getType()==material(desired)&&stack.getAmount()==1;
            switch(HubRules.slotAction(manage,fillAllowed,i,empty(stack),owned,owned?tag(stack):null,correct)){
                case KEEP->{}
                case CLEAR_MARKED->inventory.setItem(i,null);
                case INSTALL_TOOL->inventory.setItem(i,tool(p,Objects.requireNonNull(desired)));
            }
        }
        if(marked(p.getItemOnCursor()))p.setItemOnCursor(null);
    }
    private void updateTool(Player p,Tool tool){
        if(!managed(p))return;
        ItemStack old=p.getInventory().getItem(tool.slot());
        if(marked(old)&&tool.name().equals(tag(old)))p.getInventory().setItem(tool.slot(),tool(p,tool));
    }
    private void afterArrival(Player p){
        // Multiverse-Inventories may restore the destination profile during world-change handlers.
        // Reconcile only after the event, and again after delayed inventory restores.
        for(long delay:new long[]{1L,5L})Bukkit.getScheduler().runTaskLater(this,()->{
            if(!p.isOnline())return;
            syncInventory(p,managed(p));refreshVisibility(p);
        },delay);
    }
    @EventHandler public void join(PlayerJoinEvent e){afterArrival(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){
        UUID id=e.getPlayer().getUniqueId();pending.remove(id);statusRequests.remove(id);actions.remove(id);rescueAttempts.remove(id);visibilityApplied.remove(id);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void world(PlayerChangedWorldEvent e){
        Player p=e.getPlayer();pending.remove(p.getUniqueId());statusRequests.remove(p.getUniqueId());
        if(!inHub(p)&&p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)p.closeInventory();
        refreshVisibility(p);afterArrival(p);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void mode(PlayerGameModeChangeEvent e){afterArrival(e.getPlayer());}
    @EventHandler public void respawn(PlayerRespawnEvent e){afterArrival(e.getPlayer());}
    private boolean hides(Player p){return eligible(p)&&preferences.get(p.getUniqueId()).hidePlayers();}
    private void refreshVisibility(Player p){
        visibilityApplied.put(p.getUniqueId(),hides(p));
        for(Player other:Bukkit.getOnlinePlayers()){
            if(p.equals(other))continue;
            setVisibility(p,other);setVisibility(other,p);
        }
    }
    private void setVisibility(Player viewer,Player subject){
        // Bukkit tracks each plugin's hide separately; never remove another plugin's vanish.
        if(hides(viewer)&&inHub(subject))viewer.hidePlayer(this,subject);
        else viewer.showPlayer(this,subject);
    }
    private boolean save(Player p,Preference preference){
        try{preferences.put(p.getUniqueId(),preference);return true;}
        catch(IOException|RuntimeException e){getLogger().log(Level.WARNING,"Hub preference save failed",e);msg(p,"Your setting could not be saved.",RED);return false;}
    }
    private void toggle(Player p){
        if(!eligible(p))return;
        Preference next=preferences.get(p.getUniqueId()).toggle();
        if(save(p,next)){
            refreshVisibility(p);updateTool(p,Tool.VISIBILITY);
            msg(p,next.hidePlayers()?"Hub players hidden.":"Hub players visible.",GREEN);
        }
    }
    private int level(Player p){
        if(!getServer().getPluginManager().isPluginEnabled("EloadoaCore")||!getServer().getPluginManager().isPluginEnabled("PlaceholderAPI"))return -1;
        try{return CoreLevels.get(p);}catch(RuntimeException|LinkageError e){return -1;}
    }
    private void emit(Player source,Cosmetic effect){
        Location center=source.getLocation().add(0,effect==Cosmetic.CROWN||effect==Cosmetic.PRESTIGE?2.1:0.7,0);
        for(Player viewer:source.getWorld().getPlayers()){
            // Prevent particle effects from revealing hidden/vanished players.
            if(!viewer.equals(source)&&(!viewer.canSee(source)||viewer.getLocation().distanceSquared(center)>1024))continue;
            switch(effect){
                case NONE->{}
                case HEART->viewer.spawnParticle(Particle.HEART,center,2,0.35,0.25,0.35,0);
                case FLAME->viewer.spawnParticle(Particle.FLAME,center,4,0.33,0.25,0.33,0.01);
                case ENCHANT->viewer.spawnParticle(Particle.ENCHANT,center,6,0.4,0.5,0.4,0.25);
                case PORTAL->viewer.spawnParticle(Particle.PORTAL,center,5,0.4,0.45,0.4,0.1);
                case GOLD->viewer.spawnParticle(Particle.DUST,center,4,0.35,0.25,0.35,0,new Particle.DustOptions(Color.fromRGB(0xE9B75B),1f));
                case CROWN,PRESTIGE->{
                    Particle particle=effect==Cosmetic.CROWN?Particle.END_ROD:Particle.TOTEM_OF_UNDYING;
                    for(int i=0;i<6;i++){double angle=2*Math.PI*i/6;Location point=center.clone().add(Math.cos(angle)*0.42,0,Math.sin(angle)*0.42);viewer.spawnParticle(particle,point,1,0,0,0,0);}
                }
            }
        }
    }
    private void tick(){
        for(Player p:Bukkit.getOnlinePlayers()){
            syncInventory(p,managed(p));
            if(!Objects.equals(visibilityApplied.get(p.getUniqueId()),hides(p)))refreshVisibility(p);
            if(protectedHub(p)&&p.getLocation().getY()<voidY)rescue(p);
            if(!eligible(p)){
                if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)p.closeInventory();
                continue;
            }
            if(cosmetics){
                Cosmetic effect=preferences.get(p.getUniqueId()).cosmetic();
                if(effect!=Cosmetic.NONE&&effect.available(level(p)))emit(p,effect);
            }
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m&&m.kind==Kind.SELECTOR){
                requestStatus(p);renderSelector(p,m);
            }
        }
    }
    private Location spawn(){
        World world=Bukkit.getWorld(hubWorld);
        if(world==null)return null;
        String base="protection.rescue-spawn.";
        Location loc;
        if(getConfig().contains(base+"x")&&getConfig().contains(base+"y")&&getConfig().contains(base+"z"))
            loc=new Location(world,getConfig().getDouble(base+"x"),getConfig().getDouble(base+"y"),getConfig().getDouble(base+"z"),(float)getConfig().getDouble(base+"yaw"),(float)getConfig().getDouble(base+"pitch"));
        else loc=world.getSpawnLocation();
        return safeSpawn(loc)?loc:null;
    }
    private boolean safeSpawn(Location loc){
        if(loc.getWorld()==null||!loc.getWorld().getName().equals(hubWorld)
            ||!Double.isFinite(loc.getX())||!Double.isFinite(loc.getY())||!Double.isFinite(loc.getZ())
            ||Math.abs(loc.getX())>29_999_000||Math.abs(loc.getZ())>29_999_000
            ||loc.getY()<=voidY||loc.getY()<loc.getWorld().getMinHeight()+1||loc.getY()>=loc.getWorld().getMaxHeight()-1)return false;
        Block feet=loc.getBlock(),head=feet.getRelative(BlockFace.UP),floor=feet.getRelative(BlockFace.DOWN);
        return loc.getWorld().getWorldBorder().isInside(loc)&&feet.isPassable()&&head.isPassable()&&!feet.isLiquid()&&!head.isLiquid()
            &&floor.getType().isSolid()&&!Set.of(Material.MAGMA_BLOCK,Material.CACTUS,Material.CAMPFIRE,Material.SOUL_CAMPFIRE,Material.POWDER_SNOW).contains(floor.getType())
            &&!Set.of(Material.FIRE,Material.SOUL_FIRE,Material.POWDER_SNOW).contains(feet.getType());
    }
    private boolean rescue(Player p){
        if(!protectedHub(p)||p.isDead())return false;
        long time=now();Long last=rescueAttempts.get(p.getUniqueId());
        if(last!=null&&time-last<3000)return false;
        rescueAttempts.put(p.getUniqueId(),time);
        Location to=spawn();
        if(to==null){msg(p,"Hub rescue spawn is not safe. Please contact staff.",RED);return false;}
        if(!p.teleport(to,PlayerTeleportEvent.TeleportCause.PLUGIN))return false;
        p.setFallDistance(0);return true;
    }
    private void setSpawn(Player p){
        if(!p.hasPermission(ADMIN)){msg(p,"You do not have permission.",RED);return;}
        if(configBroken){msg(p,"config.yml has a mistake, so the spawn cannot be saved. Fix the file and restart first.",RED);return;}
        Location loc=p.getLocation();
        if(!safeSpawn(loc)){msg(p,"Stand on a safe solid block in the hub above the void threshold.",RED);return;}
        String base="protection.rescue-spawn.";
        getConfig().set(base+"x",loc.getX());getConfig().set(base+"y",loc.getY());getConfig().set(base+"z",loc.getZ());
        getConfig().set(base+"yaw",loc.getYaw());getConfig().set(base+"pitch",loc.getPitch());saveConfig();
        msg(p,"Hub rescue spawn saved. Existing join and /spawn locations were not changed.",GREEN);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void damage(EntityDamageEvent e){
        if(e.getEntity() instanceof Player p&&protectedHub(p)){
            if(e.getCause()==EntityDamageEvent.DamageCause.VOID){if(rescue(p))e.setCancelled(true);}
            else e.setCancelled(true);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void attack(EntityDamageByEntityEvent e){
        Entity damager=e.getDamager();
        if(damager instanceof Player p&&protectedHub(p)||damager instanceof Projectile projectile&&projectile.getShooter() instanceof Player shooter&&protectedHub(shooter))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void hunger(FoodLevelChangeEvent e){if(e.getEntity() instanceof Player p&&protectedHub(p))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void breakBlock(BlockBreakEvent e){if(protectedHub(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void placeBlock(BlockPlaceEvent e){if(protectedHub(e.getPlayer())||marked(e.getItemInHand()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void pickup(EntityPickupItemEvent e){
        if(marked(e.getItem().getItemStack())||e.getEntity() instanceof Player p&&protectedHub(p))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void hopperPickup(InventoryPickupItemEvent e){if(marked(e.getItem().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void hopperMove(InventoryMoveItemEvent e){if(marked(e.getItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(protectedHub(e.getPlayer())||marked(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void swap(PlayerSwapHandItemsEvent e){if(marked(e.getMainHandItem())||marked(e.getOffHandItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void death(PlayerDeathEvent e){e.getDrops().removeIf(this::marked);}
    @EventHandler(priority=EventPriority.HIGHEST) public void armor(PlayerArmorStandManipulateEvent e){if(protectedHub(e.getPlayer())||marked(e.getPlayerItem())||marked(e.getArmorStandItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void entityInteract(PlayerInteractEntityEvent e){
        // Do not cancel player/villager interactions: FancyNpcs needs those clicks.
        if((protectedHub(e.getPlayer())||marked(e.getPlayer().getInventory().getItem(e.getHand())))&&(e.getRightClicked() instanceof ItemFrame||e.getRightClicked() instanceof ArmorStand))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
        Player p=e.getPlayer();ItemStack stack=e.getItem();
        if(marked(stack)){
            e.setUseInteractedBlock(Event.Result.DENY);e.setUseItemInHand(Event.Result.DENY);
            if(!managed(p)||e.getHand()!=EquipmentSlot.HAND||!(e.getAction()==Action.RIGHT_CLICK_AIR||e.getAction()==Action.RIGHT_CLICK_BLOCK))return;
            Tool clicked=Tool.read(tag(stack)).orElse(null);
            if(clicked==null||clicked.slot()!=p.getInventory().getHeldItemSlot()||!actionAllowed(p))return;
            Bukkit.getScheduler().runTask(this,()->{if(p.isOnline()&&managed(p))activate(p,clicked);});
        }else if(protectedHub(p)&&e.getAction()!=Action.PHYSICAL){
            e.setUseInteractedBlock(Event.Result.DENY);e.setUseItemInHand(Event.Result.DENY);
        }
    }
    private boolean actionAllowed(Player p){
        long time=now();Long last=actions.get(p.getUniqueId());if(last!=null&&time-last<300)return false;actions.put(p.getUniqueId(),time);return true;
    }
    private void runPlayer(Player p,String command){
        if(!eligible(p))return;
        if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)p.closeInventory();
        if(!p.performCommand(command))msg(p,"That feature is unavailable. Ask staff to check the hub command.",RED);
    }
    private void activate(Player p,Tool tool){
        if(!eligible(p))return;
        switch(tool){
            case SELECTOR->selector(p);case PROFILE->runPlayer(p,profileCommand);case FOREMAN->runPlayer(p,foremanCommand);
            case GUILDS->runPlayer(p,guildCommand);case VISIBILITY->toggle(p);case COSMETICS->cosmetics(p);
        }
    }
    private enum Kind{SELECTOR,COSMETICS}
    private static final class Menu implements InventoryHolder{
        final UUID owner;final Kind kind;Inventory inventory;final Map<Integer,Consumer<Player>> actions=new HashMap<>();
        Menu(UUID owner,Kind kind){this.owner=owner;this.kind=kind;}
        @Override public Inventory getInventory(){return inventory;}
    }
    private Menu menu(Player p,Kind kind,int size,String title){
        Menu m=new Menu(p.getUniqueId(),kind);
        m.inventory=Bukkit.createInventory(m,size,c("ELOADOA  /  ",GOLD).append(c(title,PURPLE).decorate(TextDecoration.BOLD)));
        for(int i=0;i<size;i++)if(i<9||i>=size-9||i%9==0||i%9==8)m.inventory.setItem(i,item(Material.GRAY_STAINED_GLASS_PANE," ",GRAY));
        return m;
    }
    private static void put(Menu m,int slot,Material material,String title,TextColor color,Consumer<Player> click,String... lore){
        ItemStack next=item(material,title,color,lore);
        if(!next.equals(m.inventory.getItem(slot)))m.inventory.setItem(slot,next);
        if(click!=null)m.actions.put(slot,click);else m.actions.remove(slot);
    }
    private void requestStatus(Player p){
        long time=now();Long last=statusRequests.get(p.getUniqueId());
        if(last!=null&&time-last<4000)return;
        UUID nonce=UUID.randomUUID();pending.put(p.getUniqueId(),new Pending(nonce,time));statusRequests.put(p.getUniqueId(),time);
        p.sendPluginMessage(this,HubWire.CHANNEL,HubWire.request(new Request(Op.STATUS,nonce)));
    }
    @Override public void onPluginMessageReceived(String channel,Player p,byte[] bytes){
        if(!HubWire.CHANNEL.equals(channel)||!eligible(p))return;
        try{
            Response response=HubWire.readResponse(bytes);Pending req=pending.get(p.getUniqueId());
            if(req==null||!req.nonce().equals(response.nonce())||now()-req.sent()>12_000)return;
            pending.remove(p.getUniqueId());status=response;statusAt=now();
        }catch(IOException ignored){/* malformed: leave old cache untouched */}
    }
    private Response freshStatus(){return status!=null&&now()-statusAt<30_000?status:null;}
    private static String availability(Server server){return switch(server.availability()){
        case UNKNOWN->"Proxy status: unknown";case REACHABLE->"Proxy status: reachable";case UNREACHABLE->"Proxy status: not reachable";case UNCONFIGURED->"Proxy status: not registered";
    };}
    private void selector(Player p){
        if(!eligible(p))return;
        Menu m=menu(p,Kind.SELECTOR,45,"SERVER SELECTOR");renderSelector(p,m);p.openInventory(m.inventory);requestStatus(p);
    }
    private void renderSelector(Player p,Menu m){
        Response current=freshStatus();Server main=current==null?Server.unknown():current.eloadoa(),seven=current==null?Server.unknown():current.sevenCrowns();
        long local=Bukkit.getOnlinePlayers().stream().filter(other->Set.of("world","world_nether","world_the_end").contains(other.getWorld().getName())).count();
        put(m,20,Material.GRASS_BLOCK,"Eloadoa SMP",GREEN,v->runPlayer(v,eloadoaCommand),
            "Hard survival • community progression","Players in Eloadoa survival worlds: "+local,
            current==null||main.availability()==Availability.UNCONFIGURED?"Proxy count: unavailable":"Backend players (includes hub): "+main.players(),availability(main),"Click to enter • existing RTP rules apply");
        boolean canConnect=current!=null&&HubRules.allowedTransfer(sevenEnabled,current.transfersEnabled(),seven.availability());
        String state=!sevenEnabled?"Setup in progress":current==null?"Waiting for proxy status":!current.transfersEnabled()?"Transfers disabled on proxy":availability(seven);
        put(m,24,Material.GOLDEN_HELMET,"Seven Crowns SMP",GOLD,v->connect(v),
            "Countries • diplomacy • territory",current==null||seven.availability()==Availability.UNCONFIGURED?"Proxy count: unavailable":"Backend players: "+seven.players(),state,canConnect?"Click to enter":"Not available through selector");
        put(m,31,Material.NETHER_STAR,"Community Foreman",PURPLE,v->runPlayer(v,foremanCommand),"Check the community project.");
        put(m,36,Material.PLAYER_HEAD,"Profile",GOLD,v->runPlayer(v,profileCommand));
        put(m,38,Material.EMERALD,"Guilds",GREEN,v->runPlayer(v,guildCommand));
        put(m,40,Material.BLAZE_POWDER,preferences.get(p.getUniqueId()).hidePlayers()?"Show players":"Hide players",PURPLE,v->{toggle(v);renderSelector(v,m);});
        put(m,42,Material.ENDER_CHEST,"Cosmetics",PURPLE,this::cosmetics);
        put(m,44,Material.BARRIER,"Close",RED,Player::closeInventory);
    }
    private void connect(Player p){
        Response current=freshStatus();
        if(!sevenEnabled){msg(p,"Seven Crowns is still being prepared.",GRAY);return;}
        if(current==null||!HubRules.allowedTransfer(sevenEnabled,current.transfersEnabled(),current.sevenCrowns().availability())){
            msg(p,"Seven Crowns is not currently available through the selector.",RED);requestStatus(p);return;
        }
        p.closeInventory();p.sendPluginMessage(this,HubWire.CHANNEL,HubWire.request(new Request(Op.CONNECT,UUID.randomUUID())));
        msg(p,"Connecting to Seven Crowns…",GOLD);
    }
    private static Material effectIcon(Cosmetic effect){return switch(effect){
        case NONE->Material.MILK_BUCKET;case HEART->Material.POPPY;case FLAME->Material.BLAZE_POWDER;case ENCHANT->Material.ENCHANTED_BOOK;
        case PORTAL->Material.ENDER_EYE;case GOLD->Material.GOLD_INGOT;case CROWN->Material.GOLDEN_HELMET;case PRESTIGE->Material.NETHER_STAR;
    };}
    private void cosmetics(Player p){
        if(!eligible(p))return;
        if(!cosmetics){msg(p,"Hub cosmetics are disabled.",GRAY);return;}
        Menu m=menu(p,Kind.COSMETICS,54,"HUB COSMETICS");int lv=level(p);
        Preference pref=preferences.get(p.getUniqueId());
        put(m,4,Material.EXPERIENCE_BOTTLE,"Network level",GOLD,null,lv<0?"Profile unavailable — unlocks paused":"Level "+lv,"Visual rewards only. No survival advantages.");
        int[] slots={10,12,14,16,28,30,32,34};
        for(Cosmetic effect:Cosmetic.values()){
            boolean unlocked=effect.available(lv),selected=pref.cosmetic()==effect;
            String state=selected?(unlocked?"Equipped":"Equipped • waiting for profile"):(unlocked?"Click to equip":"Requires level "+effect.level());
            put(m,slots[effect.ordinal()],unlocked?effectIcon(effect):Material.GRAY_DYE,effect.label(),selected?GREEN:unlocked?GOLD:GRAY,v->equip(v,effect),state,effect==Cosmetic.NONE?"Turn particles off":"Hub-only visual effect");
        }
        put(m,45,Material.ARROW,"Back",GOLD,this::selector);
        put(m,49,Material.PAPER,"Refresh",PURPLE,this::cosmetics);
        put(m,53,Material.BARRIER,"Close",RED,Player::closeInventory);p.openInventory(m.inventory);
    }
    private void equip(Player p,Cosmetic effect){
        if(!eligible(p)||!cosmetics)return;
        if(!effect.available(level(p))){msg(p,"Your network level is unavailable or too low for that effect.",RED);cosmetics(p);return;}
        if(save(p,preferences.get(p.getUniqueId()).equip(effect))){
            msg(p,effect==Cosmetic.NONE?"Particles disabled.":"Equipped "+effect.label()+".",GREEN);
            if(effect==Cosmetic.PRESTIGE)p.showTitle(Title.title(c("NETWORK PRESTIGE",GOLD),c("Level 50",PURPLE)));
        }
        cosmetics(p);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof Menu m){
            e.setCancelled(true);
            if(!(e.getWhoClicked() instanceof Player p)||!m.owner.equals(p.getUniqueId())||!eligible(p)||e.getRawSlot()<0||e.getRawSlot()>=m.inventory.getSize()||e.getClick()!=ClickType.LEFT)return;
            Consumer<Player> action=m.actions.get(e.getRawSlot());
            if(action==null||!actionAllowed(p))return;
            Bukkit.getScheduler().runTask(this,()->{if(p.isOnline()&&eligible(p)&&p.getOpenInventory().getTopInventory().getHolder()==m)action.accept(p);});
            return;
        }
        if(marked(e.getCurrentItem())||marked(e.getCursor())){e.setCancelled(true);return;}
        if(e.getWhoClicked() instanceof Player p){
            if(e.getHotbarButton()>=0&&marked(p.getInventory().getItem(e.getHotbarButton())))e.setCancelled(true);
            if(e.getClick()==ClickType.SWAP_OFFHAND&&marked(p.getInventory().getItemInOffHand()))e.setCancelled(true);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Menu||marked(e.getOldCursor())||e.getNewItems().values().stream().anyMatch(this::marked))e.setCancelled(true);}
    @Override public boolean onCommand(CommandSender sender,Command cmd,String alias,String[] args){
        if(!(sender instanceof Player p)){sender.sendMessage("This command requires a player.");return true;}
        String sub=args.length==0?"menu":args[0].toLowerCase(Locale.ROOT);
        if(args.length>1){msg(p,"Usage: /ehub [menu|cosmetics|visibility|refresh|setspawn]",GRAY);return true;}
        if(sub.equals("setspawn")){setSpawn(p);return true;}
        if(!eligible(p)){msg(p,"Hub tools are available in the hub in normal gameplay mode.",RED);return true;}
        switch(sub){
            case "menu"->selector(p);case "cosmetics"->cosmetics(p);case "visibility"->toggle(p);
            case "refresh"->{syncInventory(p,managed(p));refreshVisibility(p);msg(p,"Hub hotbar refreshed. Occupied inventory slots were kept.",GREEN);}
            default->msg(p,"Usage: /ehub [menu|cosmetics|visibility|refresh|setspawn]",GRAY);
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args){
        if(args.length!=1)return List.of();
        var options=new ArrayList<>(List.of("menu","cosmetics","visibility","refresh"));if(sender.hasPermission(ADMIN))options.add("setspawn");
        return options.stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
