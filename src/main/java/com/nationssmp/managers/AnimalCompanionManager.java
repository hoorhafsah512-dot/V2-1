package com.nationssmp.managers;

import com.nationssmp.NationsSMP;
import com.nationssmp.data.Nation;
import com.nationssmp.data.NationAnimal;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each player gets a pack of 50 of their chosen nation animal.
 * The pack follows the player, fights mobs, and dies with the player.
 * No Citizens dependency — pure vanilla Bukkit entities.
 */
public class AnimalCompanionManager {

    private static final String META_COMPANION_OWNER = "companion_owner";
    private static final String META_IS_COMPANION    = "is_nations_companion";
    private static final int    PACK_SIZE             = 50;

    private final NationsSMP plugin;
    private final NationManager nationManager;

    /** player uuid → list of companion entity UUIDs */
    private final Map<String, List<UUID>> companions = new ConcurrentHashMap<>();
    private final Map<String, BukkitTask> aiTasks    = new ConcurrentHashMap<>();

    public AnimalCompanionManager(NationsSMP plugin, NationManager nationManager) {
        this.plugin = plugin;
        this.nationManager = nationManager;
    }

    // ── Spawn ─────────────────────────────────────────────────────────────────

    public void spawnCompanion(Player player, Nation nation) {
        if (nation.getAnimalKey() == null) return;
        despawnCompanion(player.getUniqueId());

        NationAnimal animal = NationAnimal.byKey(nation.getAnimalKey());
        EntityType   type   = getSafeEntityType(animal);
        Location     base   = player.getLocation();

        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < PACK_SIZE; i++) {
            Location loc = base.clone().add(
                (Math.random() - 0.5) * 8, 0, (Math.random() - 0.5) * 8);
            try {
                LivingEntity entity = (LivingEntity) player.getWorld().spawnEntity(loc, type);
                initEntity(entity, player, nation, animal);
                ids.add(entity.getUniqueId());
            } catch (Exception e) {
                plugin.getLogger().warning("Pack spawn failed for " + player.getName() + ": " + e.getMessage());
            }
        }

        companions.put(player.getUniqueId().toString(), ids);
        startPackAI(player);

        player.sendMessage(ChatColor.GREEN + animal.getEmoji() + " " + ids.size()
            + " " + animal.getDisplayName() + "s have rallied to your banner!");
    }

    private void initEntity(LivingEntity entity, Player player, Nation nation, NationAnimal animal) {
        entity.setCustomName(ChatColor.YELLOW + animal.getEmoji() + " " + nation.getNationName());
        entity.setCustomNameVisible(true);
        entity.setRemoveWhenFarAway(false);
        entity.setMetadata(META_IS_COMPANION,    new FixedMetadataValue(plugin, true));
        entity.setMetadata(META_COMPANION_OWNER, new FixedMetadataValue(plugin, player.getUniqueId().toString()));

        // Apply health from config
        double hp = plugin.getConfig().getDouble("companion-health", 100.0);
        try {
            var attr = entity.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (attr != null) { attr.setBaseValue(hp); entity.setHealth(hp); }
        } catch (Exception ignored) {}

        // Tame tameable mobs so they don't wander away
        if (entity instanceof Wolf wolf)   { wolf.setTamed(true); wolf.setOwner(player); }
        if (entity instanceof Cat cat)     { cat.setTamed(true);  cat.setOwner(player);  }
        if (entity instanceof Parrot par)  { par.setTamed(true);  par.setOwner(player);  }
    }

    // ── AI ────────────────────────────────────────────────────────────────────

    private void startPackAI(Player player) {
        BukkitTask old = aiTasks.remove(player.getUniqueId().toString());
        if (old != null) old.cancel();

        double dmg = plugin.getConfig().getDouble("companion-damage", 6.0);

        BukkitTask task = new org.bukkit.scheduler.BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline()) { cancel(); return; }

                List<UUID> ids = companions.get(player.getUniqueId().toString());
                if (ids == null || ids.isEmpty()) {
                    cancel();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> respawnCompanion(player), 100L);
                    return;
                }

                // Find nearest hostile to the player once per tick — shared target for whole pack
                LivingEntity target = findNearestHostile(player, 14);

                Iterator<UUID> it = ids.iterator();
                while (it.hasNext()) {
                    Entity e = Bukkit.getEntity(it.next());
                    if (e == null || !e.isValid() || e.isDead()) { it.remove(); continue; }
                    if (!(e instanceof LivingEntity companion))  { it.remove(); continue; }

                    double dist = companion.getLocation().distance(player.getLocation());

                    // Teleport if too far
                    if (dist > 50) {
                        companion.teleport(player.getLocation().clone().add(
                            (Math.random() - 0.5) * 4, 0, (Math.random() - 0.5) * 4));
                        continue;
                    }

                    if (target != null) {
                        // Charge the target
                        if (companion instanceof Mob mob) mob.getPathfinder().moveTo(target);
                        // Only deal damage if close enough (avoids 50x instant-kill)
                        if (companion.getLocation().distance(target.getLocation()) < 3.5) {
                            target.damage(dmg, companion);
                        }
                    } else if (dist > 4) {
                        // Follow player when no threat
                        if (companion instanceof Mob mob) mob.getPathfinder().moveTo(player);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);

        aiTasks.put(player.getUniqueId().toString(), task);
    }

    private LivingEntity findNearestHostile(Player player, double range) {
        LivingEntity nearest = null;
        double closest = range;
        for (Entity nearby : player.getNearbyEntities(range, range, range)) {
            if (!(nearby instanceof Monster) && !(nearby instanceof Slime)) continue;
            double d = nearby.getLocation().distance(player.getLocation());
            if (d < closest) { closest = d; nearest = (LivingEntity) nearby; }
        }
        return nearest;
    }

    // ── Despawn / Kill ────────────────────────────────────────────────────────

    public void despawnCompanion(UUID playerUUID) {
        String uid = playerUUID.toString();
        BukkitTask task = aiTasks.remove(uid);
        if (task != null) task.cancel();
        List<UUID> ids = companions.remove(uid);
        if (ids == null) return;
        for (UUID id : ids) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
    }

    /**
     * Kill a number of companions from the pack (oathbreaker punishment).
     * Returns how many were actually killed.
     */
    public int killCompanions(UUID playerUUID, int count) {
        List<UUID> ids = companions.getOrDefault(playerUUID.toString(), Collections.emptyList());
        int killed = 0;
        Iterator<UUID> it = ids.iterator();
        while (it.hasNext() && killed < count) {
            Entity e = Bukkit.getEntity(it.next());
            if (e != null) e.remove();
            it.remove();
            killed++;
        }
        return killed;
    }

    public int getPackSize(UUID playerUUID) {
        return companions.getOrDefault(playerUUID.toString(), Collections.emptyList()).size();
    }

    public void respawnCompanion(Player player) {
        Nation n = nationManager.getNation(player.getUniqueId());
        if (n == null || !n.isSetupComplete()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> spawnCompanion(player, n), 40L);
    }

    public boolean isCompanion(Entity entity) {
        return entity.hasMetadata(META_IS_COMPANION);
    }

    // ── Safe entity type resolution ───────────────────────────────────────────

    /** Prevent spawning game-breaking entity types as companions. */
    private EntityType getSafeEntityType(NationAnimal animal) {
        return switch (animal.getEntityType()) {
            case ENDER_DRAGON -> EntityType.PHANTOM;       // Dragon nation → phantoms
            case WITHER       -> EntityType.WITHER_SKELETON;
            case GIANT        -> EntityType.ZOMBIE;
            default           -> animal.getEntityType();
        };
    }
}
