package com.nationssmp.listeners;

import com.nationssmp.NationsSMP;
import com.nationssmp.data.Nation;
import com.nationssmp.data.NationAnimal;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Central death handler.
 *
 * On player death:
 *  1. Entire animal pack despawns.
 *  2. Martyr check → grave built if applicable.
 *  3. Killer's nation receives all land.
 *  4. Killer receives trophy head.
 *  5. Server broadcast.
 */
public class PlayerDeathListener implements Listener {

    private final NationsSMP plugin;

    public PlayerDeathListener(NationsSMP plugin) {
        this.plugin = plugin;
    }

    // ── Player death ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player dead       = event.getEntity();
        Nation deadNation = plugin.getNationManager().getNation(dead.getUniqueId());
        if (deadNation == null || !deadNation.isSetupComplete()) return;

        // 1. Despawn the whole animal pack
        plugin.getAnimalCompanionManager().despawnCompanion(dead.getUniqueId());

        // Determine killer
        Player killer = getKiller(dead);

        if (killer != null) {
            // 2. Martyr check
            if (plugin.getOathManager().isMartyrDeath(dead, killer)) {
                deadNation.applyMartyrTitle();
                plugin.getNationManager().saveNation(deadNation);
                plugin.getMartyrManager().buildMartyrGrave(dead, killer, deadNation);
            }

            // 3. Land transfer to killer
            plugin.getLandManager().transferLandOnKill(dead, killer);

            // 4. Trophy head for killer
            plugin.getTrophyManager().awardTrophyHead(killer, deadNation);

            // 5. Betrayal check
            plugin.getOathManager().checkForBetrayal(killer, dead);

            // 6. Death broadcast
            broadcastDeath(dead, killer, deadNation);
        }

        plugin.getNationManager().saveNation(deadNation);
    }

    // ── Respawn — restore pack ────────────────────────────────────────────────

    @org.bukkit.event.EventHandler
    public void onPlayerRespawn(org.bukkit.event.player.PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Nation n = plugin.getNationManager().getNation(player.getUniqueId());
            if (n == null || !n.isSetupComplete()) return;
            plugin.getAnimalCompanionManager().respawnCompanion(player);
            player.sendMessage(ChatColor.YELLOW + "Your nation endures. Your pack has returned.");
        }, 60L);
    }

    // ── Entity damage — oath betrayal + Glitch protection ────────────────────

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        // Glitch is invulnerable
        if (event.getEntity() instanceof LivingEntity le
                && plugin.getGlitchManager().isGlitch(le)) {
            event.setCancelled(true);
            return;
        }

        // Player hitting player
        if (event.getEntity() instanceof Player victim
                && event.getDamager() instanceof Player attacker) {
            plugin.getOathManager().checkForBetrayal(attacker, victim);
            plugin.getLegendaryItemManager().enforceItemRestrictions(attacker);
        }

        // Obsidian sword hitting dragon
        if (event.getEntity() instanceof EnderDragon dragon
                && event.getDamager() instanceof Player swordWielder) {
            ItemStack hand = swordWielder.getInventory().getItemInMainHand();
            if (plugin.getLegendaryItemManager().isObsidianSword(hand)) {
                event.setCancelled(true);
                plugin.getDragonManager().onObsidianSwordHitDragon(swordWielder, dragon);
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Player getKiller(Player dead) {
        var cause = dead.getLastDamageCause();
        if (cause instanceof EntityDamageByEntityEvent edbe) {
            if (edbe.getDamager() instanceof Player p) return p;
            if (edbe.getDamager() instanceof Projectile proj
                    && proj.getShooter() instanceof Player p) return p;
        }
        return null;
    }

    private void broadcastDeath(Player dead, Player killer, Nation deadNation) {
        NationAnimal deadAnimal   = NationAnimal.byKey(deadNation.getAnimalKey());
        Nation killerNation       = plugin.getNationManager().getNation(killer.getUniqueId());
        NationAnimal killerAnimal = killerNation != null
            ? NationAnimal.byKey(killerNation.getAnimalKey()) : null;

        String killerStr = killerAnimal != null
            ? killerAnimal.getEmoji() + " " + killer.getName() + " OF " + killerNation.getNationName().toUpperCase()
            : killer.getName();

        Bukkit.broadcastMessage(ChatColor.DARK_RED + "☠ " + deadAnimal.getEmoji() + " "
            + dead.getName() + " OF " + deadNation.getNationName().toUpperCase()
            + " HAS FALLEN to " + killerStr + "!");
    }
}
