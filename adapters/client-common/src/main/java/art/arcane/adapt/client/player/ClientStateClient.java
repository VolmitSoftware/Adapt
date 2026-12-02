package art.arcane.adapt.client.player;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.screenfx.HudWidgetClient;
import art.arcane.adapt.mod.fidelity.state.ClientStates;
import art.arcane.adapt.mod.fidelity.state.PlayerStates;
import art.arcane.adapt.mod.fidelity.state.PlayerWindows;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AnvilMenu;

/**
 * The local player's half of {@code ClientStatePort} and {@code UseTimePort}: windows in {@link PlayerWindows#CLIENT}
 * that the player mixins read, the guard arc, and the anvil's struck-through cost.
 */
public final class ClientStateClient {
    private static final String GUARD_KEY = "guard";
    private static final int RELEASE_GRACE_TICKS = 3;
    private static int guardTicks;
    private static boolean wasBlocking;
    private static int lastUseTick = Integer.MIN_VALUE;
    private static int anvilVanilla = -1;
    private static int anvilReduced = -1;

    private ClientStateClient() {
    }

    /** A client state frame, on the client thread. */
    public static void accept(FxFrame.ClientState frame) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        Id kind = frame.kind();
        FxArgs args = frame.args();
        int ticks = (int) args.number(ClientStates.TICKS, 0.0D);
        int now = player.tickCount;
        PlayerWindows table = PlayerWindows.CLIENT;
        if (kind.equals(ClientStates.GUARD_WINDOW)) {
            guardTicks = Math.max(0, ticks);
        } else if (kind.equals(ClientStates.ATTACK_CHARGE)) {
            PlayerStates.attackCharge(player, (float) args.number(ClientStates.CHARGE, 1.0D));
        } else if (kind.equals(ClientStates.USE_TIME)) {
            Id item = Id.tryParse(args.text(ClientStates.ITEM, ""));
            table.open(player.getUUID(), ClientStates.useKind(item), args.number(ClientStates.FACTOR, 1.0D), item, now,
                ticks);
        } else if (kind.equals(ClientStates.USE_TIME_CLEAR)) {
            table.closeAll(player.getUUID(), ClientStates.USE_TIME);
        } else if (kind.equals(ClientStates.ENTITY_SWING)) {
            Entity seen = player.level().getEntity(args.integer(ClientStates.ENTITY, -1));
            if (seen != null) {
                table.open(seen.getUUID(), ClientStates.SWING_SPEED, args.number(ClientStates.FACTOR, 1.0D), null,
                    seen.tickCount, ticks);
            }
        } else if (kind.equals(ClientStates.ANVIL_COST)) {
            anvilVanilla = (int) args.number(ClientStates.VANILLA, -1.0D);
            anvilReduced = (int) args.number(ClientStates.REDUCED, -1.0D);
        } else {
            table.open(player.getUUID(), kind, args.number(ClientStates.FACTOR, 1.0D), null, now, ticks);
        }
    }

    /** One client tick in a world. */
    public static void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (player.isUsingItem()) {
            lastUseTick = player.tickCount;
        }
        boolean blocking = player.isBlocking();
        if (blocking && !wasBlocking && guardTicks > 0) {
            HudWidgetClient.accept(new FxFrame.Hud(HudWidgets.CLOSING_ARC, FxArgs.builder()
                .number(HudWidgets.TICKS, guardTicks).text(HudWidgets.KEY, GUARD_KEY).build()));
            guardTicks = 0;
        }
        wasBlocking = blocking;
        PlayerStates.holdEffects(player);
        if (anvilReduced >= 0 && !(player.containerMenu instanceof AnvilMenu)) {
            anvilVanilla = -1;
            anvilReduced = -1;
        }
    }

    public static void reset() {
        PlayerWindows.CLIENT.clearAll();
        guardTicks = 0;
        wasBlocking = false;
        lastUseTick = Integer.MIN_VALUE;
        anvilVanilla = -1;
        anvilReduced = -1;
    }

    /** Whether the local player keeps sprinting through an item use or a release that would stop it. */
    public static boolean keepsSprint(LocalPlayer player) {
        if (!PlayerWindows.CLIENT.active(player.getUUID(), ClientStates.KEEP_SPRINT, player.tickCount)) {
            return false;
        }
        return player.isUsingItem() || player.tickCount - lastUseTick <= RELEASE_GRACE_TICKS;
    }

    /** Whether the hurt camera tilt is skipped now. */
    public static boolean suppressesHurtTilt() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.isAlive()
            && PlayerWindows.CLIENT.active(player.getUUID(), ClientStates.HURT_TILT, player.tickCount);
    }

    /**
     * The pitch factor for a sound of {@code source} starting now: the open sound pitch window's factor for world
     * sounds, 1 for music and interface sounds or with no window.
     */
    public static float soundPitch(String source) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || "MUSIC".equals(source) || "MASTER".equals(source) || "UI".equals(source)) {
            return 1.0F;
        }
        return (float) PlayerWindows.CLIENT.factor(player.getUUID(), ClientStates.SOUND_PITCH, player.tickCount);
    }

    /** The hand a left-click attack swings. */
    public static InteractionHand attackHand(InteractionHand hand) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && hand == InteractionHand.MAIN_HAND
                && PlayerWindows.CLIENT.active(player.getUUID(), ClientStates.OFFHAND_ATTACKS, player.tickCount)) {
            return InteractionHand.OFF_HAND;
        }
        return hand;
    }

    /** The anvil cost line's argument: the vanilla cost struck through beside {@code cost} when it was reduced. */
    public static Object anvilCost(Object cost) {
        if (anvilReduced < 0 || anvilVanilla <= anvilReduced || !(cost instanceof Integer shown)
                || shown != anvilReduced) {
            return cost;
        }
        MutableComponent line = Component.empty();
        line.append(Component.literal(Integer.toString(anvilVanilla))
            .withStyle(ChatFormatting.STRIKETHROUGH, ChatFormatting.GRAY));
        line.append(Component.literal(" " + anvilReduced));
        return line;
    }
}
