package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.gameplay.FixtureVersion;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Typed entity state for assertions, in place of regexes over {@code data get entity}. */
public final class EntityProbe {
    public static final List<String> FIELDS = List.of("health", "maxHealth", "effects", "fire", "pos", "velocity", "target", "tags",
            "armor", "armorValue", "absorption", "mainhand", "offhand", "ai", "shieldCooldown", "lastRitesMillis", "movementSpeed", "mainhandCount",
            "hourglassDeadline", "blood", "flowStacks", "remainingAir", "timeDebt", "comboStacks", "food", "saturation",
            "apexStacks", "frenzyBonus", "stoneStacks", "bloodTrails");
    /** One RCON reply must hold the whole array. */
    public static final int MAX_MATCHES = 16;
    private static final double POSITION_SCALE = 1_000.0;
    private static final double VELOCITY_SCALE = 10_000.0;
    private static final double HEALTH_SCALE = 100.0;

    private EntityProbe() {
    }

    public static List<String> fields(String list) {
        Set<String> fields = new LinkedHashSet<>();
        for (String field : list.split(",")) {
            if (!FIELDS.contains(field)) {
                throw new IllegalArgumentException("Unknown entity field '" + field + "'; known: " + String.join(",", FIELDS));
            }
            fields.add(field);
        }
        return List.copyOf(fields);
    }

    public static JsonArray describe(List<Entity> entities, List<String> fields, double originX, double originY, double originZ) {
        if (entities.size() > MAX_MATCHES) {
            throw new IllegalArgumentException("Selector matched " + entities.size() + " entities; narrow it to " + MAX_MATCHES + " or fewer");
        }
        JsonArray described = new JsonArray();
        for (Entity entity : entities) {
            described.add(describe(entity, fields, originX, originY, originZ));
        }
        return described;
    }

    /** The entity's uuid and type, then each field in order; pos is relative to the origin, living fields are null on other entities. */
    public static JsonObject describe(Entity entity, List<String> fields, double originX, double originY, double originZ) {
        JsonObject out = new JsonObject();
        out.addProperty("uuid", entity.getUniqueId().toString());
        out.addProperty("type", entity.getType().getKey().toString());
        LivingEntity living = entity instanceof LivingEntity candidate ? candidate : null;
        for (String field : fields) {
            out.add(field, switch (field) {
                case "health" -> living == null ? JsonNull.INSTANCE : number(round(living.getHealth(), HEALTH_SCALE));
                case "maxHealth" -> living == null ? JsonNull.INSTANCE : maxHealth(living);
                case "effects" -> living == null ? JsonNull.INSTANCE : effects(living);
                case "fire" -> number(Math.max(0, entity.getFireTicks()));
                case "pos" -> position(entity.getLocation(), originX, originY, originZ);
                case "velocity" -> vector(entity.getVelocity());
                case "target" -> target(entity);
                case "tags" -> tags(entity);
                case "armor" -> armor(living);
                case "armorValue" -> living == null ? JsonNull.INSTANCE
                        : number(round(BukkitRefs.living(living).attributeValue(Attributes.ARMOR), HEALTH_SCALE));
                case "movementSpeed" -> living == null ? JsonNull.INSTANCE
                        : number(round(BukkitRefs.living(living).attributeValue(Attributes.MOVEMENT_SPEED), VELOCITY_SCALE));
                case "hourglassDeadline" -> entity instanceof Player player
                        ? number(BukkitRefs.player(player).data().getOrDefault(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), 0L))
                        : JsonNull.INSTANCE;
                case "blood" -> entity instanceof Player player ? AdaptApi.content().adaptation(CrimsonTide.ID)
                        .filter(CrimsonTide.class::isInstance).map(CrimsonTide.class::cast)
                        .<JsonElement>map(tide -> number(round(tide.blood(BukkitRefs.player(player)), HEALTH_SCALE)))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "flowStacks" -> entity instanceof Player player ? AdaptApi.content().adaptation(TempestFlow.ID)
                        .filter(TempestFlow.class::isInstance).map(TempestFlow.class::cast)
                        .<JsonElement>map(flow -> number(flow.flow.stacks(player.getUniqueId(), System.currentTimeMillis())))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "apexStacks" -> entity instanceof Player player ? AdaptApi.content().adaptation(ApexPredator.ID)
                        .filter(ApexPredator.class::isInstance).map(ApexPredator.class::cast)
                        .<JsonElement>map(apex -> {
                            UUID id = player.getUniqueId();
                            long now = System.currentTimeMillis();
                            UUID prey = apex.ramps.target(id, apex.getDecayMillis(), now);
                            return number(prey == null ? 0 : apex.ramps.stacks(id, prey, apex.getDecayMillis(), now));
                        }).orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "frenzyBonus" -> entity instanceof Player player ? AdaptApi.content().adaptation(BloodFrenzy.ID)
                        .filter(BloodFrenzy.class::isInstance).map(BloodFrenzy.class::cast)
                        .<JsonElement>map(frenzy -> number(round(frenzy.bonus(BukkitRefs.player(player)), VELOCITY_SCALE)))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "bloodTrails" -> entity instanceof Player player ? AdaptApi.content().adaptation(StalkersTrail.ID)
                        .filter(StalkersTrail.class::isInstance).map(StalkersTrail.class::cast)
                        .<JsonElement>map(trail -> number(trail.wounds.prey(BukkitRefs.player(player), 32D).size()))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "stoneStacks" -> entity instanceof Player player ? AdaptApi.content().adaptation(EternalPick.ID)
                        .filter(EternalPick.class::isInstance).map(EternalPick.class::cast)
                        .<JsonElement>map(pick -> number(pick.hardening.stacks(BukkitRefs.player(player))))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "timeDebt" -> entity instanceof Player player ? AdaptApi.content().adaptation(ChronosBorrowedTime.ID)
                        .filter(ChronosBorrowedTime.class::isInstance).map(ChronosBorrowedTime.class::cast)
                        .<JsonElement>map(borrowed -> number(round(borrowed.debt.owed(player.getUniqueId()), VELOCITY_SCALE)))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "comboStacks" -> entity instanceof Player player ? AdaptApi.content().adaptation(UnbrokenCombo.ID)
                        .filter(UnbrokenCombo.class::isInstance).map(UnbrokenCombo.class::cast)
                        .<JsonElement>map(chain -> number(chain.stacks(BukkitRefs.player(player))))
                        .orElse(JsonNull.INSTANCE) : JsonNull.INSTANCE;
                case "food" -> entity instanceof Player player ? number(player.getFoodLevel()) : JsonNull.INSTANCE;
                case "saturation" -> entity instanceof Player player ? number(round(player.getSaturation(), HEALTH_SCALE)) : JsonNull.INSTANCE;
                case "remainingAir" -> living == null ? JsonNull.INSTANCE : number(living.getRemainingAir());
                case "lastRitesMillis" -> entity instanceof Player player
                        ? number(TragoulLastRites.DEATH_SAVE.remaining(BukkitRefs.player(player), System.currentTimeMillis())) : JsonNull.INSTANCE;
                case "mainhandCount" -> living == null || living.getEquipment() == null ? JsonNull.INSTANCE
                        : number(stackCount(living.getEquipment().getItemInMainHand()));
                case "absorption" -> living == null ? JsonNull.INSTANCE : number(round(living.getAbsorptionAmount(), HEALTH_SCALE));
                case "mainhand" -> living == null || living.getEquipment() == null ? JsonNull.INSTANCE : item(living.getEquipment().getItemInMainHand());
                case "offhand" -> living == null || living.getEquipment() == null ? JsonNull.INSTANCE : item(living.getEquipment().getItemInOffHand());
                case "shieldCooldown" -> entity instanceof Player player ? number(player.getCooldown(Material.SHIELD)) : JsonNull.INSTANCE;
                case "ai" -> living == null ? JsonNull.INSTANCE : new JsonPrimitive(living.hasAI());
                default -> throw new IllegalArgumentException("Unknown entity field " + field);
            });
        }
        return out;
    }

    private static JsonElement maxHealth(LivingEntity living) {
        AttributeInstance max = living.getAttribute(FixtureVersion.MAX_HEALTH);
        return max == null ? JsonNull.INSTANCE : number(round(max.getValue(), HEALTH_SCALE));
    }

    private static JsonElement effects(LivingEntity living) {
        List<PotionEffect> active = new ArrayList<>(living.getActivePotionEffects());
        active.sort(Comparator.comparing((PotionEffect effect) -> effect.getType().getKey().toString()));
        JsonObject effects = new JsonObject();
        for (PotionEffect effect : active) {
            JsonObject entry = new JsonObject();
            entry.addProperty("amplifier", effect.getAmplifier());
            entry.addProperty("duration", effect.getDuration());
            effects.add(effect.getType().getKey().toString(), entry);
        }
        return effects;
    }

    private static JsonElement position(Location location, double originX, double originY, double originZ) {
        JsonArray position = new JsonArray();
        position.add(round(location.getX() - originX, POSITION_SCALE));
        position.add(round(location.getY() - originY, POSITION_SCALE));
        position.add(round(location.getZ() - originZ, POSITION_SCALE));
        return position;
    }

    private static JsonElement vector(Vector velocity) {
        JsonArray vector = new JsonArray();
        vector.add(round(velocity.getX(), VELOCITY_SCALE));
        vector.add(round(velocity.getY(), VELOCITY_SCALE));
        vector.add(round(velocity.getZ(), VELOCITY_SCALE));
        return vector;
    }

    private static JsonElement target(Entity entity) {
        LivingEntity target = entity instanceof Mob mob ? mob.getTarget() : null;
        if (target == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject out = new JsonObject();
        out.addProperty("uuid", target.getUniqueId().toString());
        out.addProperty("type", target.getType().getKey().toString());
        if (target instanceof Player player) {
            out.addProperty("name", player.getName());
        }
        return out;
    }

    private static JsonElement tags(Entity entity) {
        JsonArray tags = new JsonArray();
        for (String tag : new TreeSet<>(entity.getScoreboardTags())) {
            tags.add(tag);
        }
        return tags;
    }

    /** Head, chest, legs, feet. */
    private static JsonElement armor(LivingEntity living) {
        EntityEquipment equipment = living == null ? null : living.getEquipment();
        if (equipment == null) {
            return JsonNull.INSTANCE;
        }
        JsonArray armor = new JsonArray();
        armor.add(item(equipment.getHelmet()));
        armor.add(item(equipment.getChestplate()));
        armor.add(item(equipment.getLeggings()));
        armor.add(item(equipment.getBoots()));
        return armor;
    }

    private static int stackCount(ItemStack stack) {
        return stack == null || stack.getType() == Material.AIR ? 0 : stack.getAmount();
    }

    private static JsonElement item(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return JsonNull.INSTANCE;
        }
        JsonObject item = new JsonObject();
        item.addProperty("id", stack.getType().getKey().toString());
        item.addProperty("count", stack.getAmount());
        ItemMeta meta = stack.getItemMeta();
        item.addProperty("damage", meta instanceof Damageable damageable ? damageable.getDamage() : 0);
        return item;
    }

    private static JsonPrimitive number(Number value) {
        return new JsonPrimitive(value);
    }

    private static double round(double value, double scale) {
        return Math.round(value * scale) / scale;
    }
}
