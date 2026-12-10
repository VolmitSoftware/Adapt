package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.engine.item.AdaptItems;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import art.arcane.adapt.gameplay.PaperFallback;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** The {@code /adaptqa proof probe} state dump: everything a proof case asserts on, read on the player's own thread. */
final class ProofProbe {
    private static final long TICK_MILLIS = 50L;

    private ProofProbe() {
    }

    static JsonObject probe(Player player) {
        PlayerRef ref = BukkitRefs.player(player);
        AdaptPlayer adaptPlayer = ProofFixtures.runtime(ref);
        PlayerData data = adaptPlayer.getData();
        JsonObject result = new JsonObject();
        result.addProperty("player", player.getName());
        result.addProperty("tick", tick(player));
        result.addProperty("health", player.getHealth());
        result.addProperty("maxHealth", ref.attributeValue(Id.minecraft("max_health")));
        result.addProperty("absorption", player.getAbsorptionAmount());
        result.addProperty("food", player.getFoodLevel());
        result.addProperty("saturation", player.getSaturation());
        result.addProperty("gamemode", player.getGameMode().name().toLowerCase(Locale.ROOT));
        result.addProperty("fireTicks", player.getFireTicks());
        result.addProperty("freezeTicks", player.getFreezeTicks());
        result.addProperty("fallDistance", player.getFallDistance());
        result.addProperty("remainingAir", player.getRemainingAir());
        result.addProperty("sneaking", player.isSneaking());
        result.addProperty("onGround", player.isOnGround());
        result.add("location", location(player.getLocation()));
        Vector motion = player.getVelocity();
        JsonObject velocity = new JsonObject();
        velocity.addProperty("x", motion.getX());
        velocity.addProperty("y", motion.getY());
        velocity.addProperty("z", motion.getZ());
        result.add("velocity", velocity);
        result.add("effects", effects(ref));
        result.add("attributes", attributes(ref));
        result.addProperty("xpLevel", player.getLevel());
        result.addProperty("xpProgress", player.getExp());
        result.addProperty("debug", AdaptDebugMode.isActive(player.getUniqueId()));
        result.addProperty("masteryCost", Masteries.masteryCost());
        result.addProperty("capstoneCost", Masteries.capstoneCost());
        JsonObject power = new JsonObject();
        power.addProperty("used", data.getUsedPower());
        power.addProperty("max", data.getMaxPower());
        power.addProperty("available", data.getAvailablePower());
        power.addProperty("masterLevel", data.getLevel());
        result.add("power", power);
        result.add("skills", skills(data));
        result.add("adaptations", adaptations(data));
        result.add("mutations", mutations(data));
        result.add("cooldowns", ProofCooldowns.running(player.getUniqueId()));
        result.add("cooldownSources", ProofCooldowns.sources(player.getUniqueId()));
        result.add("inventory", inventory(player.getInventory()));
        result.addProperty("heldSlot", player.getInventory().getHeldItemSlot());
        ItemStack cursor = player.getItemOnCursor();
        result.add("cursor", cursor.getType().isAir() ? JsonNull.INSTANCE : item(-1, cursor));
        result.add("openWindow", openWindow(player));
        return result;
    }

    static long tick(Player player) {
        try {
            return PaperFallback.currentTick();
        } catch (UnsupportedOperationException folia) {
            return player.getWorld().getGameTime();
        }
    }

    static JsonObject location(Location at) {
        JsonObject location = new JsonObject();
        location.addProperty("world", at.getWorld() == null ? null : at.getWorld().getName());
        location.addProperty("x", at.getX());
        location.addProperty("y", at.getY());
        location.addProperty("z", at.getZ());
        location.addProperty("yaw", at.getYaw());
        location.addProperty("pitch", at.getPitch());
        return location;
    }

    private static JsonArray effects(PlayerRef player) {
        JsonArray effects = new JsonArray();
        for (EffectInstance effect : player.effects()) {
            JsonObject detail = new JsonObject();
            detail.addProperty("id", effect.type().toString());
            detail.addProperty("amplifier", effect.amplifier());
            detail.addProperty("duration", effect.durationTicks());
            effects.add(detail);
        }
        return effects;
    }

    private static JsonObject attributes(PlayerRef player) {
        JsonObject attributes = new JsonObject();
        for (Id attribute : Fixtures.host().registries().ids(RegistryKind.ATTRIBUTE)) {
            if (player.hasAttribute(attribute)) {
                attributes.addProperty(attribute.toString(), player.attributeValue(attribute));
            }
        }
        return attributes;
    }

    private static JsonObject skills(PlayerData data) {
        JsonObject skills = new JsonObject();
        for (Skill<?> skill : registry().getSkills()) {
            if (skill instanceof MutatedSkill) {
                continue;
            }
            PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
            boolean masterworked = data.isMasterworked(skill.getId());
            JsonObject entry = new JsonObject();
            entry.addProperty("level", line == null ? 0 : line.getLevel());
            entry.addProperty("xp", line == null ? 0D : line.getXp());
            entry.addProperty("pooledXp", line == null ? 0D : line.getPooledXp());
            entry.addProperty("knowledge", line == null ? 0L : line.getKnowledge());
            entry.addProperty("enabled", skill.isEnabled());
            entry.addProperty("masterworked", masterworked);
            entry.addProperty("perk", masterworked && !SkillHost.of(skill).masterworkPerk().isEmpty() ? ProofFixtures.perkId(skill) : null);
            entry.addProperty("mutatedInto", data.mutationOf(SkillHost.lineKey(skill)) == null ? null : data.mutationOf(SkillHost.lineKey(skill)).key());
            JsonArray masteries = new JsonArray();
            for (Mastery mastery : skill.getMasteries()) {
                if (data.hasMastery(mastery.id())) {
                    masteries.add(mastery.id().toString());
                }
            }
            entry.add("masteries", masteries);
            entry.addProperty("capstone", data.hasCapstone(skill.getId()));
            entry.addProperty("capstoneOffered", Masteries.hasCapstone(skill));
            skills.add(skill.getId().path(), entry);
        }
        return skills;
    }

    private static JsonObject adaptations(PlayerData data) {
        JsonObject adaptations = new JsonObject();
        for (PlayerSkillLine line : data.getSkillLines().values()) {
            if (line == null) {
                continue;
            }
            Map<String, PlayerAdaptation> stored = line.getAdaptations();
            for (Map.Entry<String, PlayerAdaptation> entry : stored.entrySet()) {
                if (entry.getValue() != null && entry.getValue().getLevel() > 0) {
                    adaptations.addProperty(entry.getKey(), entry.getValue().getLevel());
                }
            }
        }
        return adaptations;
    }

    private static JsonArray mutations(PlayerData data) {
        JsonArray mutations = new JsonArray();
        SkillRegistry registry = registry();
        for (SkillPair pair : data.getMutations()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("lead", pair.lead().path());
            entry.addProperty("partner", pair.partner().path());
            entry.addProperty("line", pair.key());
            MutatedSkill skill = registry.getMutatedSkill(pair);
            entry.addProperty("skill", skill == null ? null : skill.getId().toString());
            PlayerSkillLine line = data.getSkillLineNullable(pair.key());
            entry.addProperty("level", line == null ? 0 : line.getLevel());
            entry.addProperty("knowledge", line == null ? 0L : line.getKnowledge());
            JsonObject upgrades = new JsonObject();
            JsonObject abilities = new JsonObject();
            JsonObject other = new JsonObject();
            if (line != null) {
                Map<String, PlayerAdaptation> stored = line.getAdaptations();
                for (Map.Entry<String, PlayerAdaptation> held : stored.entrySet()) {
                    int level = held.getValue() == null ? 0 : held.getValue().getLevel();
                    if (level <= 0) {
                        continue;
                    }
                    if (isAbility(skill, held.getKey())) {
                        abilities.addProperty(held.getKey(), level);
                    } else if (held.getKey().contains("/upgrade/")) {
                        upgrades.addProperty(held.getKey(), level);
                    } else {
                        other.addProperty(held.getKey(), level);
                    }
                }
            }
            entry.add("upgrades", upgrades);
            entry.add("abilities", abilities);
            entry.add("other", other);
            mutations.add(entry);
        }
        return mutations;
    }

    private static boolean isAbility(MutatedSkill skill, String id) {
        if (skill == null) {
            return false;
        }
        for (MutationAdaptation ability : skill.getMutationAdaptations()) {
            if (ability.getId().toString().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static JsonArray inventory(PlayerInventory inventory) {
        JsonArray items = new JsonArray();
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (stack != null && !stack.getType().isAir()) {
                items.add(item(slot, stack));
            }
        }
        return items;
    }

    static JsonObject item(int slot, ItemStack stack) {
        JsonObject item = new JsonObject();
        if (slot >= 0) {
            item.addProperty("slot", slot);
        }
        String custom = customId(stack);
        item.addProperty("id", custom != null ? custom : stack.getType().getKey().toString());
        item.addProperty("custom", custom != null);
        item.addProperty("material", stack.getType().getKey().toString());
        item.addProperty("count", stack.getAmount());
        item.addProperty("name", name(stack));
        return item;
    }

    /** The Adapt id production recognises the stack by (the item guard's definitions, Golemancy's data key); null for vanilla. */
    static String customId(ItemStack stack) {
        ItemRef ref = BukkitRefs.item(stack);
        GolemItemKind kind = GolemItems.kindOf(ref).orElse(null);
        if (kind != null) {
            StringBuilder id = new StringBuilder(GolemItems.NAMESPACE).append(':').append(kind.id());
            GolemItems.coreOf(ref).ifPresent(role -> id.append('/').append(role.name().toLowerCase(Locale.ROOT)));
            GolemItems.nodeTypeOf(ref).ifPresent(type -> id.append('/').append(type.name().toLowerCase(Locale.ROOT)));
            GolemItems.runeOf(ref).ifPresent(rune -> id.append('/').append(rune.aspect().name().toLowerCase(Locale.ROOT)).append('/').append(rune.tier()));
            return id.toString();
        }
        CustomItem.Definition<?> definition = AdaptItems.of(ref);
        return definition == null ? null : definition.id().toString();
    }

    private static String name(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return null;
        }
        return PaperFallback.itemName(meta);
    }

    private static com.google.gson.JsonElement openWindow(Player player) {
        InventoryView view = player.getOpenInventory();
        InventoryType type = view.getType();
        if (type == InventoryType.CRAFTING || type == InventoryType.CREATIVE) {
            return JsonNull.INSTANCE;
        }
        JsonObject window = new JsonObject();
        window.addProperty("type", type.name().toLowerCase(Locale.ROOT));
        window.addProperty("size", view.getTopInventory().getSize());
        window.addProperty("title", PaperFallback.windowTitle(view));
        return window;
    }

    private static SkillRegistry registry() {
        return Objects.requireNonNull(AdaptCore.get().getAdaptServer(), "Adapt server is not running").getSkillRegistry();
    }

    static long millisToTicks(long millis) {
        return (millis + TICK_MILLIS - 1) / TICK_MILLIS;
    }
}
