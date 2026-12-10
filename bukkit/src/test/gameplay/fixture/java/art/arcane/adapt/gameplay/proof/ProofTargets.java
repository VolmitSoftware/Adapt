package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;

/**
 * {@code /adaptqa proof target <player> <selector>}: the state of a target the actor acts on, a player by name or the
 * entity nearest the actor carrying the scoreboard tag {@code selector}: health, effects, attributes, motion, and the
 * target-side marks the sword adaptations keep (Bloody Blade's bleed, Hamstring's stacks, Poisoned Blade's poison).
 * The marks are read from the registered adaptation instances, the same maps their handlers consult.
 */
final class ProofTargets {
    private ProofTargets() {
    }

    static JsonObject target(Player actor, String selector) {
        LivingRef target = find(BukkitRefs.player(actor), selector);
        JsonObject result = new JsonObject();
        result.addProperty("selector", selector);
        result.addProperty("found", target != null);
        result.addProperty("ok", target != null);
        if (target == null) {
            return result;
        }
        result.addProperty("type", target.type().toString());
        result.addProperty("health", target.health());
        result.addProperty("dead", target.isDead());
        result.add("location", ProofGolems.location(target.location()));
        Vec3 motion = target.velocity();
        JsonObject velocity = new JsonObject();
        velocity.addProperty("x", motion.x());
        velocity.addProperty("y", motion.y());
        velocity.addProperty("z", motion.z());
        result.add("velocity", velocity);
        result.add("effects", effects(target));
        JsonObject attributes = new JsonObject();
        for (Id attribute : Fixtures.host().registries().ids(RegistryKind.ATTRIBUTE)) {
            if (target.hasAttribute(attribute)) {
                attributes.addProperty(attribute.toString(), target.attributeValue(attribute));
            }
        }
        result.add("attributes", attributes);
        result.add("marks", marks(actor.getUniqueId(), target));
        result.add("actorWeather", actorWeather(BukkitRefs.player(actor)));
        return result;
    }

    static JsonArray effects(LivingRef entity) {
        JsonArray effects = new JsonArray();
        for (EffectInstance effect : entity.effects()) {
            JsonObject detail = new JsonObject();
            detail.addProperty("id", effect.type().toString());
            detail.addProperty("amplifier", effect.amplifier());
            detail.addProperty("duration", effect.durationTicks());
            effects.add(detail);
        }
        return effects;
    }

    private static LivingRef find(PlayerRef actor, String selector) {
        Player named = Bukkit.getPlayerExact(selector);
        if (named != null) {
            return BukkitRefs.player(named);
        }
        Loc at = actor.location();
        LivingRef nearest = null;
        double best = Double.MAX_VALUE;
        for (EntityRef entity : actor.world().entities()) {
            if (!(entity instanceof LivingRef living) || !Fixtures.tags(entity).contains(selector)) {
                continue;
            }
            double distance = entity.location().distanceSquared(at);
            if (distance < best) {
                best = distance;
                nearest = living;
            }
        }
        return nearest;
    }

    /** Seaborne's own wetness answers for the actor: wet, calling a squall, standing in one, rained on. */
    private static JsonObject actorWeather(PlayerRef actor) {
        JsonObject weather = new JsonObject();
        try {
            weather.addProperty("isWet", SeaborneWet.isWet(actor));
            weather.addProperty("squalling", SeaborneWet.squalling(actor.uuid()));
            weather.addProperty("inSquall", SeaborneWet.inSquall(actor));
            weather.addProperty("rainingOn", SeaborneWet.isRainingOn(actor));
        } catch (RuntimeException failure) {
            weather.addProperty("error", String.valueOf(failure.getMessage()));
        }
        return weather;
    }

    private static JsonObject marks(UUID actor, LivingRef target) {
        JsonObject marks = new JsonObject();
        try {
            addMarks(marks, actor, target);
        } catch (RuntimeException failure) {
            marks.addProperty("error", String.valueOf(failure.getMessage()));
        }
        return marks;
    }

    private static void addMarks(JsonObject marks, UUID actor, LivingRef target) {
        marks.addProperty("poisoned", target.hasEffect(Id.minecraft("poison")));
        marks.addProperty("catalogIsRegistered",
            AdaptApi.content().adaptation(SwordsBloodyBlade.ID).orElse(null) == Fixtures.adaptation(SwordsBloodyBlade.class));
        marks.addProperty("bleeding", bleeding(target));
        marks.addProperty("hamstringStacks", hamstringStacks(target));
        marks.addProperty("poisonMark", mapped(SwordsPoisonedBlade.class, Fixtures.adaptation(SwordsPoisonedBlade.class), "poisonSource", target.uuid()) != null);
        marks.addProperty("bleedMark", mapped(SwordsBloodyBlade.class, Fixtures.adaptation(SwordsBloodyBlade.class), "bleedSource", target.uuid()) != null);
        marks.addProperty("bloodTrail", Fixtures.adaptation(HunterBloodTrail.class).wounds.trails(actor, target.uuid()));
    }

    /** Bloody Blade's own answer to whether the target still bleeds from it, the check Venomed Edge makes. */
    private static boolean bleeding(LivingRef target) {
        try {
            SwordsBloodyBlade blade = Fixtures.adaptation(SwordsBloodyBlade.class);
            Method bleeding = SwordsBloodyBlade.class.getDeclaredMethod("bleeding", LivingRef.class);
            bleeding.setAccessible(true);
            return (boolean) bleeding.invoke(blade, target);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    /** The Hamstring stack count on the target, 0 with none. */
    private static int hamstringStacks(LivingRef target) {
        Object stack = mapped(SwordsHamstring.class, Fixtures.adaptation(SwordsHamstring.class), "stacks", target.uuid());
        if (stack == null) {
            return 0;
        }
        try {
            Method count = stack.getClass().getDeclaredMethod("count");
            count.setAccessible(true);
            return (int) count.invoke(stack);
        } catch (ReflectiveOperationException failure) {
            return -1;
        }
    }

    private static Object mapped(Class<?> type, Object adaptation, String field, UUID key) {
        try {
            Field declared = type.getDeclaredField(field);
            declared.setAccessible(true);
            Object map = declared.get(adaptation);
            return map instanceof Map<?, ?> values ? values.get(key) : null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
    }
}
