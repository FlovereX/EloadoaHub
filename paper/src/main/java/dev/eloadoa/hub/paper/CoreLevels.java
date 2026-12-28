package dev.eloadoa.hub.paper;

import dev.eloadoa.hub.common.HubRules;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.entity.Player;

/** Isolated optional integration. Cached Core level is only used for hub cosmetics. */
final class CoreLevels {
    static int get(Player player){return HubRules.parseLevel(PlaceholderAPI.setPlaceholders(player,"%eloadoacore_level%"));}
}
