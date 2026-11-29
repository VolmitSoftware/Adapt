package art.arcane.adapt.gameplay;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.engine.component.ComponentSupport;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ArmorStats;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import com.google.gson.JsonObject;

import java.util.List;

/**
 * Console checks of armor recognition: {@code armorqa probe <item>} prints what every armor rule answers, {@code armorqa
 * wear <player> <head> <chest> <legs> <feet>} puts items (ids, whole stacks in the platform's string form, or {@code -}
 * for nothing) in the player's armor slots, ticks the player once so the pieces apply, and prints how armored Adapt finds
 * them, {@code armorqa status <player>} prints the same for what the player already wears, {@code armorqa hurt <player>
 * <damage>} has a still zombie hit the player and prints the health lost and the TragOul XP asked for, and {@code armorqa
 * punch <player> <damage>} has the player hit a still zombie with a bare fist and prints the zombie's health lost.
 * Players come from {@code toolqa spawn}.
 */
public final class ArmorDetectionFixture {
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET);
    private static final String EMPTY = "-";

    private ArmorDetectionFixture() {
    }

    public static void execute(FixtureSender sender, FixturePlatform platform, String[] args) {
        try {
            switch (args.length == 0 ? "" : args[0]) {
                case "probe" -> GameplayFixture.sendJson(sender, "ARMOR PROBE", probe(item(args[1])));
                case "wear" -> GameplayFixture.sendJson(sender, "ARMOR WEAR", wear(platform, online(args[1]), args));
                case "status" -> GameplayFixture.sendJson(sender, "ARMOR STATUS", armored(online(args[1])));
                case "hurt" -> GameplayFixture.sendJson(sender, "ARMOR HURT", hurt(online(args[1]),
                        Double.parseDouble(args[2])));
                case "punch" -> GameplayFixture.sendJson(sender, "ARMOR PUNCH", punch(online(args[1]),
                        Double.parseDouble(args[2])));
                default -> sender.send("ADAPT_QA ERROR armorqa probe|wear|status|hurt|punch");
            }
        } catch (RuntimeException failure) {
            sender.send("ADAPT_QA ERROR armorqa " + failure);
        }
    }

    private static JsonObject probe(ItemRef item) {
        JsonObject result = new JsonObject();
        result.addProperty("item", item.type().toString());
        result.addProperty("match", Armor.match(item).name());
        result.addProperty("slot", String.valueOf(Armor.slotOf(item)));
        result.addProperty("equipmentSlot", String.valueOf(Fixtures.items().armorSlot(item)));
        JsonObject stats = new JsonObject();
        for (EquipmentSlot slot : SLOTS) {
            ArmorStats value = Fixtures.items().armorStats(item, slot);
            if (value.grantsArmor()) {
                stats.addProperty(slot.name(), value.armor() + "/" + value.toughness());
            }
        }
        result.add("stats", stats);
        return result;
    }

    private static JsonObject wear(FixturePlatform platform, PlayerRef player, String[] args) {
        for (int index = 0; index < SLOTS.size(); index++) {
            String value = args.length > index + 2 ? args[index + 2] : EMPTY;
            player.inventory().setArmor(SLOTS.get(index), value.equals(EMPTY) ? Fixtures.items().empty()
                    : item(value));
        }
        platform.tickProbePlayer(player);
        return armored(player);
    }

    private static JsonObject armored(PlayerRef player) {
        JsonObject result = new JsonObject();
        JsonObject pieces = new JsonObject();
        for (EquipmentSlot slot : SLOTS) {
            ItemRef item = player.inventory().armor(slot);
            if (!item.isEmpty()) {
                pieces.addProperty(slot.name(), item.type() + " " + Armor.match(item).name() + " worn="
                        + Armor.isWorn(item, slot) + " points=" + Armor.points(item, slot));
            }
        }
        result.add("pieces", pieces);
        result.addProperty("points", Armor.points(player));
        result.addProperty("armored", Armor.isArmored(player));
        result.addProperty("glassCannonArmor", ComponentSupport.getArmorValue(player));
        result.addProperty("armorAttribute", player.attributeValue(Attributes.ARMOR));
        return result;
    }

    private static JsonObject hurt(PlayerRef player, double damage) {
        LivingRef zombie = still(player);
        double xpBefore = requested(player, "tragoul");
        double healthBefore = player.health();
        player.damage(damage, zombie);
        JsonObject result = armored(player);
        result.addProperty("healthLost", healthBefore - player.health());
        result.addProperty("tragoulXp", requested(player, "tragoul") - xpBefore);
        player.setHealth(player.maxHealth());
        zombie.remove();
        return result;
    }

    private static JsonObject punch(PlayerRef player, double damage) {
        LivingRef zombie = still(player);
        player.inventory().setMainHand(Fixtures.items().empty());
        player.inventory().setOffHand(Fixtures.items().empty());
        double healthBefore = zombie.health();
        zombie.damage(damage, player);
        JsonObject result = armored(player);
        result.addProperty("zombieHealthLost", healthBefore - zombie.health());
        zombie.remove();
        return result;
    }

    private static LivingRef still(PlayerRef player) {
        Loc at = player.location();
        return Fixtures.spawnStill(player.world(), "zombie", at.x() + 1.5D, at.y(), at.z());
    }

    private static double requested(PlayerRef player, String skill) {
        AdaptPlayer runtime = AdaptCore.get().getAdaptServer().getOnlineAdaptPlayer(player.uuid());
        double total = 0D;
        if (runtime != null) {
            String prefix = Id.adapt(skill) + "/";
            for (XpEarnings.SourceSnapshot source : runtime.getData().getXpEarnings().snapshot()) {
                if (source.source().startsWith(prefix)) {
                    total += source.requested();
                }
            }
        }
        return total;
    }

    /** An item id, or a whole stack in the platform's own string form when it starts with a brace. */
    private static ItemRef item(String value) {
        return value.startsWith("{") ? Fixtures.items().decode(value) : Fixtures.item(value);
    }

    private static PlayerRef online(String name) {
        PlayerRef player = Fixtures.host().player(name);
        if (player == null) {
            throw new IllegalArgumentException("no online player " + name);
        }
        return player;
    }
}
