package dev.eloadoa.hub.common;

import java.util.*;

public final class HubRules {
    private HubRules(){}
    public enum Tool {
        SELECTOR(0),PROFILE(1),FOREMAN(2),GUILDS(4),VISIBILITY(7),COSMETICS(8);
        private final int slot;
        Tool(int slot){this.slot=slot;}
        public int slot(){return slot;}
        public static Optional<Tool> at(int slot){return Optional.ofNullable(switch(slot){case 0->SELECTOR;case 1->PROFILE;case 2->FOREMAN;case 4->GUILDS;case 7->VISIBILITY;case 8->COSMETICS;default->null;});}
        public static Optional<Tool> read(String marker){
            try{return Optional.of(valueOf(marker));}catch(IllegalArgumentException|NullPointerException e){return Optional.empty();}
        }
    }
    public enum Cosmetic {
        NONE(0,"None"),HEART(5,"Heart trail"),FLAME(10,"Flame aura"),ENCHANT(15,"Enchanting aura"),
        PORTAL(20,"Portal aura"),GOLD(30,"Golden trail"),CROWN(40,"Crown of light"),PRESTIGE(50,"Network prestige");
        private final int level;private final String label;
        Cosmetic(int level,String label){this.level=level;this.label=label;}
        public int level(){return level;}public String label(){return label;}
        public boolean available(int networkLevel){return this==NONE||(networkLevel>=level&&networkLevel<=50);}
    }
    public record Preference(boolean hidePlayers,Cosmetic cosmetic){
        public Preference{Objects.requireNonNull(cosmetic);}
        public static Preference defaults(){return new Preference(false,Cosmetic.NONE);}
        public Preference toggle(){return new Preference(!hidePlayers,cosmetic);}
        public Preference equip(Cosmetic choice){return new Preference(hidePlayers,choice);}
    }
    /** An absent profile is unknown, never level zero or a free unlock. */
    public static int parseLevel(String text){
        if(text==null||!text.matches("[1-9][0-9]?"))return -1;
        int level=Integer.parseInt(text);return level<=50?level:-1;
    }
    public static boolean allowedTransfer(boolean paperEnabled,boolean proxyEnabled,HubWire.Availability state){
        return paperEnabled&&proxyEnabled&&state==HubWire.Availability.REACHABLE;
    }
    public static boolean safeCommand(String command){
        return command!=null&&command.length()<=180&&!command.isBlank()&&!command.startsWith("/")&&command.equals(command.strip())&&command.chars().noneMatch(Character::isISOControl);
    }
    public enum SlotAction { KEEP, CLEAR_MARKED, INSTALL_TOOL }
    /** Normal inventory objects are never overwritten; only empty or marked slots may change. */
    public static SlotAction slotAction(boolean managed,int slot,boolean empty,boolean marked,String marker,boolean correctStack){
        return slotAction(managed,true,slot,empty,marked,marker,correctStack);
    }
    public static SlotAction slotAction(boolean managed,boolean fillAllowed,int slot,boolean empty,boolean marked,String marker,boolean correctStack){
        if(!marked&&!empty)return SlotAction.KEEP;
        Tool wanted=managed?Tool.at(slot).orElse(null):null;
        if(wanted==null)return marked?SlotAction.CLEAR_MARKED:SlotAction.KEEP;
        if(marked&&wanted.name().equals(marker)&&correctStack&&!empty)return SlotAction.KEEP;
        return fillAllowed?SlotAction.INSTALL_TOOL:marked?SlotAction.CLEAR_MARKED:SlotAction.KEEP;
    }
}
