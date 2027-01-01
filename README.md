# EloadoaHub v0.1.1

Hub navigation, player visibility and visual progression for the existing Eloadoa Network. Paper 1.21.11 (Java 21) and Velocity 4.4.1 (Java 25 runtime). No hub schematic, new worlds, network database, or replacement for your existing plugins.

## Downloads

- [EloadoaHub-Paper-0.1.1.jar](dist/EloadoaHub-Paper-0.1.1.jar) — **Eloadoa Paper backend only**
- [EloadoaHub-Velocity-0.1.1.jar](dist/EloadoaHub-Velocity-0.1.1.jar) — **Velocity proxy only**
- [SHA256SUMS](dist/SHA256SUMS)

Do not install either jar on Seven Crowns. Keep EloadoaCore, EloadoaGuilds, BetterRTP, Skript, FancyNpcs, WorldGuard, Multiverse-Core and Multiverse-Inventories. This plugin does not replace or edit them.

## First install

1. Schedule downtime. Back up the Eloadoa backend (especially all world/player inventory data and Multiverse-Inventories profiles) and proxy config.
2. Stop Eloadoa Paper and Velocity. Upload each jar to its designated `plugins/` folder.
3. Start Eloadoa Paper and Velocity. Wait for both to finish booting. Look for the EloadoaHub enabled/ready console messages. No edits to ports, forwarding secrets, or the proxy's normal server routing are needed.
4. In the `hub` world, stand on a safe, solid full block at your hub's central arrival location and run `/ehub setspawn` as staff. This saves a **void rescue position only**; it does not change Essentials, Multiverse, vanilla join spawning, or the existing NPCs.
5. Switch to survival/adventure gameplay (staff with a bypass permission will not see managed tools). Run `/ehub refresh` and right-click the compass. The selector may take several seconds to receive its first ping results.
6. Test as a normal, non-OP account before opening this to all players. Use the staging checklist below.

### Hub-only hotbar

| Slot | Tool |
|---|---|
| 1 | Compass — server selector |
| 2 | Your player head — EloadoaCore profile |
| 3 | Nether star — Foreman information |
| 5 | Emerald — EloadoaGuilds dashboard |
| 8 | Blaze powder — toggle other hub players |
| 9 | Ender chest — cosmetics |

The plugin fills only empty reserved slots. It never overwrites normal items, never clears the player's normal inventory, never changes gamemode, and never copies or restores player inventory snapshots. It recognizes its own tools with a namespaced persistent metadata marker. It defers reconciliation until after world changes and rechecks both hub and survival inventories for marked tools, preserving Multiverse's inventory ownership. It will not fill an empty slot while the player holds an ordinary item on the cursor. A marked item is blocked from menus, moving/dropping, swapping, or being used outside the hub. If a player's ordinary items occupy all intended slots, `/ehub` works without requiring an empty hotbar. Other plugins' GUIs and NPC interactions remain supported; no changes are made to existing NPC actions.

### Selector and commands

The two backends are configured by their Velocity keys (default `eloadoa`, `sevencrowns`). The Velocity companion asynchronously pings them every ten seconds, reports proxy-connected players rather than a maximum player count, and replies to the Paper backend on a private channel. Missing, stale and failed pings are distinguished from a reachable server with zero players. Paper also counts local players in `world`, `world_nether` and `world_the_end` separately from the Eloadoa backend total (which includes the hub). Reported reachability does not guarantee a successful player transfer.

The Eloadoa button executes `rtp world world` **as the player**, respecting BetterRTP permissions and cooldown. It does not teleport directly into an arbitrary location or elevate privileges. If your existing Eloadoa NPC uses a different player command, match that command in `plugins/EloadoaHub/config.yml`. Existing BetterRTP permissions must already allow the configured command. Never grant broad RTP admin permissions to regular players.

The profile and guild buttons use their namespaced commands to avoid collisions. The Foreman defaults to the existing `/project` command in the installed Skript. If your NPC uses a different Foreman GUI command, set `commands.foreman` to the exact player-executed command (without a leading slash). No donations, phase unlocks or guild rules are modified.

Seven Crowns is **paused in the new selector by default**, because its Earth world is unfinished. The existing Seven Crowns NPC and other proxy routes are unchanged. When ready, edit these settings and restart both servers:
- Paper: `seven-crowns.enabled: true` in `plugins/EloadoaHub/config.yml`.
- Velocity: `seven-crowns-transfers=true` in `plugins/eloadoahub/config.properties` (Velocity's plugin data folder; confirm generated location).
- Velocity keys: `hub-backend=eloadoa`, `seven-crowns-backend=sevencrowns`.

Both toggles must be enabled and the target reachable. The companion accepts only a fixed transfer request from the player's current, configured hub backend. It consumes client messages on its channel, rate-limits requests and does not accept arbitrary destinations, player identities or commands. Preserve your existing Velocity modern forwarding and the backend firewall; a plugin channel is not a substitute for trusted backend network isolation.

### Protection and cosmetics

Regular hub players cannot break/place blocks, damage entities or other players, take normal damage, lose hunger, pick up/drop items, or manipulate item frames/armor stands through the normal protected actions. Existing WorldGuard protections remain important; this plugin is not a replacement for a complete hub protection or anti-cheat setup. Creative/spectator and explicitly bypassed staff are exempt from hub protection and tool management. Void rescue starts below Y=0 by default; change `protection.void-y` to suit the floating island. World spawn is used only if safe and no rescue position is configured. If rescue fails, it does not suppress vanilla void damage (other plugins may still block damage).

Visibility choice is per-player and saved between restarts. Only other actual hub players are hidden by this plugin, never NPCs; leaving the hub restores this plugin's own hide effect without changing another plugin's vanish. Particles are sent only to nearby viewers who can see their source.

Cosmetics use the existing read-only Core PlaceholderAPI network level. If Core/PAPI has no valid, fresh level, locked effects do not activate. Equip choices are saved in `preferences.properties`; rechecked whenever particles are emitted. No XP, money, combat effects, scoreboard teams, prefixes, or permissions are changed. Level-50 prestige displays a short title when equipped, not repeatedly on a timer.

| Level | Effect |
|---|---|
| 0 | No particles |
| 5 | Hearts |
| 10 | Flames |
| 15 | Enchantment |
| 20 | Portal |
| 30 | Gold dust |
| 40 | Crown ring |
| 50 | Prestige ring + equip title |

## Commands and permissions

- `/ehub` (alias `/hubmenu`) — selector in hub
- `/ehub refresh` — reconcile available hotbar slots
- `/ehub visibility` — toggle other hub players
- `/ehub cosmetics` — choose unlocked visuals
- `/ehub setspawn` — staff-only rescue location
- `eloadoa.hub.use` — default true; regular hub features
- `eloadoa.hub.admin` — default OP; set rescue position
- `eloadoa.hub.bypass` — default false; staff may grant explicitly. If a rank inherits a wildcard permission, check its effective bypass value. Creative and spectator also bypass.
- `/hub` and `/spawn` are deliberately not registered, so existing navigation is untouched.

## Test before public use

- Two regular players: empty reserved slots get tools; occupied slots remain intact. Open `/ehub` with a full hotbar and test a normal item held on the cursor.
- Attempt drops, shift-click, drag, offhand swap, numbered hotbar swaps and double-click on hub tools; normal items in external plugin GUIs remain usable. Verify your normal world inventory survives hub → survival → hub, logout/rejoin, death and restart, including armor and offhand. No marked hub item may stay in a survival inventory. Keep the existing hub inventory group separate using Multiverse-Inventories.
- Click each button in survival/adventure mode at hub. Check the existing NPCs still work. Verify RTP respects the normal cooldown and permission errors. Check the Foreman action uses the intended command; verify profile and guild menus.
- Hide other players, switch worlds, return, change game mode, reconnect, and toggle visibility again. Confirm existing vanish plugins still work.
- Use `/ehub setspawn` and test a controlled fall with no valuables. Hub damage/hunger protection must not affect survival.
- Use a level-1 profile, confirm cosmetic locks; test higher-level accounts and restarting/returning to hub. Temporarily unavailable Core/PAPI should not give free unlocks.
- Open the selector with Velocity connected; main backend counts and Seven Crowns status should populate. Seven Crowns transfers remain disabled by default; only test actual switching after both configs are deliberately enabled and that server is ready.

Stopping for rollback: set `hotbar.enabled: false`, restart and have affected players revisit the hub and survival to reconcile saved profiles before removing the jar. The plugin removes its marked online inventory items on disable, but stored/offline inventory profiles can still contain marked hub items until restored. Back up before removing, and remove only the two Hub jars; Core, Guilds, NPC and world data are independent.

## Source build and verification

Build the Maven reactor with **JDK 25** (the Velocity 4.4.1 API uses Java 25 bytecode) and Maven, using `mvn clean package`. Modules compile with release 21; the Paper plugin runs on your Java 21 Paper server. Velocity itself still needs Java 25. Maven test-phase executable harnesses verify the shared protocol, preference storage, cosmetic thresholds, slot ownership decisions and proxy request cooldowns. The runtime APIs are provided dependencies, not bundled into the jars.

Release binaries were compiled using ECJ against the existing exact Paper 1.21.11 and Velocity 4.4.1 API jars, with 2,111 standalone checks passing. Live server startup, Multiverse inventory reconciliation, GUI behavior, FancyNpcs interactions, PAPI rendering and actual network transfers require the in-game checklist above.
