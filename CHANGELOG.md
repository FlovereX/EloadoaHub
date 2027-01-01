# Changelog

## Unreleased
- A malformed Paper `config.yml` is reported and left unchanged instead of being replaced with defaults. The hub keeps running on built-in settings until the file is fixed, and `/ehub setspawn` is refused.
- An older config still gains new settings. A complete config is no longer rewritten at every start.

## 0.1.0
- Hub-only hotbar with six tools, no destructive inventory snapshots or overwrites.
- Dedicated Paper selector and Velocity status/transfer bridge, with paused Seven Crowns transfer defaults.
- Existing player-executed RTP, profile, guild and Foreman command integrations.
- Hub-local damage, hunger, item and block protection; safe configurable void rescue.
- Player visibility toggle, saved preferences and opt-in network-level visual unlocks.
- Paper 1.21.11 / Java 21, Velocity 4.4.1 / Java 25 runtime. No other plugin data migration.
- Compile and standalone tests complete; live testing required.
