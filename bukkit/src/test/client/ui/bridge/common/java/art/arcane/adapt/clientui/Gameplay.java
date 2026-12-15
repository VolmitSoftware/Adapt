package art.arcane.adapt.clientui;

import art.arcane.adapt.clientui.mixin.KeyMappingClicks;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gameplay input at the key-mapping layer. The hidden client never grabs the pointer, so mouse callbacks only grab and
 * return; held actions here set the mappings directly every tick and let continueAttack run without a grabbed pointer.
 * Held, clicked and sequenced actions also press the mapping's bound key or mouse button as the physical state reports
 * it, for code that reads keys past the key table.
 */
public final class Gameplay {
    private static final Map<Action, Long> HELD = new EnumMap<>(Action.class);
    private static final Map<Action, Long> TAPPED = new EnumMap<>(Action.class);
    private static final Set<Integer> MOUSE = ConcurrentHashMap.newKeySet();
    private static final long CLICK_TICKS = 2L;
    private static long tick;
    private static JumpSequence jumps;
    private static JsonArray jumpTrace = new JsonArray();
    private static JsonArray entityTrace = new JsonArray();
    private static JsonArray effectTrace = new JsonArray();
    private static long entityTraceEnd;
    private static double entityTraceRadius;

    private Gameplay() {
    }

    enum Action {
        ATTACK, USE, FORWARD, BACK, LEFT, RIGHT, JUMP, SNEAK, SPRINT;

        KeyMapping mapping(Options options) {
            return switch (this) {
                case ATTACK -> options.keyAttack;
                case USE -> options.keyUse;
                case FORWARD -> options.keyUp;
                case BACK -> options.keyDown;
                case LEFT -> options.keyLeft;
                case RIGHT -> options.keyRight;
                case JUMP -> options.keyJump;
                case SNEAK -> options.keyShift;
                case SPRINT -> options.keySprint;
            };
        }

        static Action of(String name) {
            try {
                return valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("action must be attack, use, forward, back, left, right, jump, sneak or sprint");
            }
        }
    }

    static void hold(Minecraft client, String name, boolean down, long ticks) {
        Action action = Action.of(name);
        KeyMapping mapping = action.mapping(client.options);
        if (down) {
            HELD.put(action, ticks > 0 ? tick + ticks : Long.MAX_VALUE);
            mapping.setDown(true);
            physical(mapping, true);
        } else {
            HELD.remove(action);
            mapping.setDown(false);
            physical(mapping, false);
        }
    }

    /** Queues one press of the mapping, as a real click would: attack swings at the crosshair entity or the air. */
    static void click(Minecraft client, String name) {
        Action action = Action.of(name);
        KeyMapping mapping = action.mapping(client.options);
        KeyMappingClicks clicks = (KeyMappingClicks) mapping;
        clicks.adaptUiSetClicks(clicks.adaptUiClicks() + 1);
        TAPPED.put(action, tick + CLICK_TICKS);
        physical(mapping, true);
    }

    static void releaseAll(Minecraft client) {
        for (Action action : HELD.keySet()) {
            action.mapping(client.options).setDown(false);
            physical(action.mapping(client.options), false);
        }
        for (Action action : TAPPED.keySet()) {
            physical(action.mapping(client.options), false);
        }
        HELD.clear();
        TAPPED.clear();
        MOUSE.clear();
    }

    /** Whether mouse button {@code button} (0 left, 1 right, 2 middle) is held by a synthetic action. */
    public static boolean mouseDown(int button) {
        return MOUSE.contains(button);
    }

    /** The mouse key value as 0 left, 1 right, 2 middle; the version's own button constants differ (26.3 counts from 1). */
    private static int button(int value) {
        if (value == InputConstants.MOUSE_BUTTON_LEFT) {
            return 0;
        }
        if (value == InputConstants.MOUSE_BUTTON_RIGHT) {
            return 1;
        }
        return value == InputConstants.MOUSE_BUTTON_MIDDLE ? 2 : -1;
    }

    /** Presses or lets go of the key or mouse button the mapping is bound to, as the physical state reports it. */
    private static void physical(KeyMapping mapping, boolean down) {
        InputConstants.Key key = InputConstants.getKey(mapping.saveString());
        if (key.equals(InputConstants.UNKNOWN)) {
            return;
        }
        if (key.getType() == InputConstants.Type.MOUSE) {
            int button = button(key.getValue());
            if (down) {
                MOUSE.add(button);
            } else {
                MOUSE.remove(button);
            }
        } else {
            Keys.hold(key.getValue(), down);
        }
    }

    /**
     * Presses {@code action} (jump unless named) for {@code tap} ticks at each offset of {@code presses} (client ticks
     * after the call, the first normally 0) and records every tick until the player lands after the last press, at most
     * 80 ticks. Exact tick offsets make double taps that HTTP round trips under load can merge into one tick.
     */
    static void jumpSequence(Minecraft client, String action, long[] presses, long tap) {
        if (jumps != null) {
            jumps.mapping.setDown(false);
            physical(jumps.mapping, false);
        }
        jumps = new JumpSequence(Action.of(action).mapping(client.options), presses, Math.max(1L, tap));
        jumpTrace = new JsonArray();
    }

    /**
     * Records every client tick for {@code ticks} ticks the arrows and living entities within {@code radius} blocks of
     * the player as the client simulates them: position, motion and hurt time.
     */
    static void traceEntities(long ticks, double radius) {
        entityTrace = new JsonArray();
        effectTrace = new JsonArray();
        entityTraceEnd = tick + Math.max(1L, ticks);
        entityTraceRadius = radius;
    }

    static void tick(Minecraft client) {
        tick++;
        if (jumps != null) {
            jumps.tick(client);
        }
        if (tick <= entityTraceEnd) {
            sampleEntities(client);
            if (client.player != null) {
                effectTrace.add(Effects.sample(client.player, tick));
            }
        }
        TAPPED.entrySet().removeIf(entry -> {
            if (tick < entry.getValue()) {
                return false;
            }
            if (!HELD.containsKey(entry.getKey())) {
                physical(entry.getKey().mapping(client.options), false);
            }
            return true;
        });
        if (HELD.isEmpty()) {
            return;
        }
        HELD.entrySet().removeIf(entry -> {
            KeyMapping mapping = entry.getKey().mapping(client.options);
            if (tick >= entry.getValue()) {
                mapping.setDown(false);
                physical(mapping, false);
                return true;
            }
            mapping.setDown(true);
            return false;
        });
    }

    public static boolean attacking() {
        return HELD.containsKey(Action.ATTACK);
    }

    static void look(Minecraft client, float yaw, float pitch) {
        LocalPlayer player = client.player;
        if (player == null) {
            throw new IllegalStateException("Not connected to a server");
        }
        float clamped = Math.max(-90.0F, Math.min(90.0F, pitch));
        player.setYRot(yaw);
        player.setXRot(clamped);
        player.yRotO = yaw;
        player.xRotO = clamped;
    }

    /** The Adapt layers the server sent for the local player (LayerClient, read reflectively; empty without Adapt). */
    private static JsonArray layers(Minecraft client) {
        JsonArray result = new JsonArray();
        if (client.player == null) {
            return result;
        }
        try {
            Class<?> owner = Class.forName("art.arcane.adapt.client.layer.LayerClient");
            Object found = owner.getMethod("layers", int.class).invoke(null, client.player.getId());
            if (found instanceof java.util.List<?> list) {
                for (Object layer : list) {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("layer", String.valueOf(layer.getClass().getMethod("layer").invoke(layer)));
                    entry.addProperty("item", String.valueOf(layer.getClass().getMethod("item").invoke(layer)));
                    entry.addProperty("expiresAt", ((Number) layer.getClass().getMethod("expiresAt").invoke(layer)).longValue());
                    result.add(entry);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException absent) {
            return result;
        }
        return result;
    }

    static void describe(Minecraft client, JsonObject player) {
        if (client.player != null) {
            player.addProperty("yaw", client.player.getYRot());
            player.addProperty("pitch", client.player.getXRot());
        }
        JsonArray held = new JsonArray();
        for (Action action : HELD.keySet()) {
            held.add(action.name().toLowerCase(Locale.ROOT));
        }
        player.add("held", held);
        player.add("jumpTrace", snapshot(jumpTrace));
        player.add("entityTrace", snapshot(entityTrace));
        player.add("effectTrace", snapshot(effectTrace));
        player.add("layers", layers(client));
        player.addProperty("entityTraceRunning", tick <= entityTraceEnd);
        player.addProperty("jumpSequenceRunning", jumps != null);
        HitResult hit = client.hitResult;
        JsonObject target = new JsonObject();
        target.addProperty("type", hit == null ? "NONE" : hit.getType().name());
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = block.getBlockPos();
            target.addProperty("x", pos.getX());
            target.addProperty("y", pos.getY());
            target.addProperty("z", pos.getZ());
            if (client.level != null) {
                target.addProperty("block", client.level.getBlockState(pos).getBlock().getDescriptionId());
            }
        } else if (hit instanceof EntityHitResult entity) {
            target.addProperty("entity", entity.getEntity().getType().getDescriptionId());
        }
        player.add("target", target);
    }

    // The mailbox serializes state off the client thread. Trace rows are complete when appended,
    // but the array can gain another row before serialization finishes.
    private static JsonArray snapshot(JsonArray rows) {
        JsonArray copy = new JsonArray(rows.size());
        copy.addAll(rows);
        return copy;
    }

    private static void sampleEntities(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            return;
        }
        double limit = entityTraceRadius * entityTraceRadius;
        for (Entity entity : client.level.entitiesForRendering()) {
            boolean arrow = "entity.minecraft.arrow".equals(entity.getType().getDescriptionId());
            if ((!arrow && !(entity instanceof LivingEntity)) || entity == player || entity.distanceToSqr(player) > limit) {
                continue;
            }
            Vec3 motion = entity.getDeltaMovement();
            JsonObject entry = new JsonObject();
            entry.addProperty("t", tick);
            entry.addProperty("id", entity.getId());
            entry.addProperty("arrow", arrow);
            entry.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            entry.addProperty("invisible", entity.isInvisible());
            entry.addProperty("x", entity.getX());
            entry.addProperty("y", entity.getY());
            entry.addProperty("z", entity.getZ());
            entry.addProperty("vx", motion.x);
            entry.addProperty("vy", motion.y);
            entry.addProperty("vz", motion.z);
            entry.addProperty("yaw", entity.getYRot());
            entry.addProperty("pitch", entity.getXRot());
            entry.addProperty("glowing", entity.isCurrentlyGlowing());
            if (entity instanceof LivingEntity living) {
                entry.addProperty("hurt", living.hurtTime);
                entry.addProperty("health", living.getHealth());
                entry.addProperty("main", BuiltInRegistries.ITEM.getKey(living.getMainHandItem().getItem()).toString());
                entry.addProperty("off", BuiltInRegistries.ITEM.getKey(living.getOffhandItem().getItem()).toString());
                entry.addProperty("usingItem", living.isUsingItem());
                entry.addProperty("blocking", living.isBlocking());
                entry.addProperty("useTicks", living.getTicksUsingItem());
                entry.addProperty("walk", living.walkAnimation.speed());
                entry.addProperty("swing", SwingState.active(living));
            }
            entityTrace.add(entry);
        }
    }

    private static final class JumpSequence {
        private final KeyMapping mapping;
        private final long[] presses;
        private final long tap;
        private long index;
        private boolean wasAirborne;

        private JumpSequence(KeyMapping mapping, long[] presses, long tap) {
            this.mapping = mapping;
            this.presses = presses;
            this.tap = tap;
        }

        private void tick(Minecraft client) {
            LocalPlayer player = client.player;
            if (player == null) {
                jumps = null;
                return;
            }
            boolean down = false;
            long last = 0L;
            for (long press : presses) {
                down |= index >= press && index < press + tap;
                last = Math.max(last, press + tap);
            }
            mapping.setDown(down);
            physical(mapping, down);
            JsonObject entry = new JsonObject();
            entry.addProperty("i", index);
            entry.addProperty("jump", down);
            entry.addProperty("ground", player.onGround());
            entry.addProperty("x", player.getX());
            entry.addProperty("y", player.getY());
            entry.addProperty("z", player.getZ());
            entry.addProperty("mayfly", player.getAbilities().mayfly);
            entry.addProperty("flying", player.getAbilities().flying);
            jumpTrace.add(entry);
            wasAirborne |= !player.onGround();
            index++;
            if (index > 80 || index > last && wasAirborne && player.onGround()) {
                mapping.setDown(false);
                physical(mapping, false);
                jumps = null;
            }
        }
    }
}
