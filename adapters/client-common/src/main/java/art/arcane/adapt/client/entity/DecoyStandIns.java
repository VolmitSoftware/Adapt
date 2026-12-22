package art.arcane.adapt.client.entity;

import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.client.layer.LayerClient;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.mixin.fidelity.UseItemAccess;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.entity.AdaptDecoy;
import art.arcane.adapt.mod.registry.entity.DecoyDress;
import art.arcane.adapt.mod.registry.entity.DecoyLook;
import art.arcane.adapt.platform.value.Id;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/** One client-only stand-in player per decoy, kept at the decoy's position, turn and, when asked, its owner's gear. */
public final class DecoyStandIns {
    private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
        EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final Map<AdaptDecoy, RemotePlayer> STAND_INS = new WeakHashMap<>();
    private static final Map<Integer, Integer> LOOKS = new ConcurrentHashMap<>();
    private static final Map<AdaptDecoy, Integer> SEEN_SWINGS = new WeakHashMap<>();
    private static final Map<AdaptDecoy, String> SEEN_SKINS = new WeakHashMap<>();
    private static final Id TINT_LAYER = Id.adapt("decoy/tint");
    private static final Id COAT_LAYER = Id.adapt("decoy/packed");

    private DecoyStandIns() {
    }

    /** The stand-in for this decoy, created on first use; null while the decoy has no owner or level. */
    static RemotePlayer of(AdaptDecoy decoy) {
        UUID owner = decoy.owner();
        if (owner == null || !(decoy.level() instanceof ClientLevel level)) {
            return null;
        }
        Minecraft client = Minecraft.getInstance();
        Player player = client.player;
        if (player != null && owner.equals(player.getUUID()) && client.options.getCameraType().isFirstPerson()
                && Decoy.obscuresView(player.getX() - decoy.getX(), player.getEyeY() - decoy.getY(),
                        player.getZ() - decoy.getZ())) {
            return null;
        }
        RemotePlayer stand = STAND_INS.get(decoy);
        if (stand == null || stand.level() != level || !stand.getUUID().equals(owner)) {
            stand = new RemotePlayer(level, profile(owner));
            stand.setId(-1 - decoy.getId());
            STAND_INS.put(decoy, stand);
        }
        boolean newTick = stand.tickCount != decoy.tickCount;
        follow(stand, decoy);
        DecoyDress dress = decoy.dress();
        for (EquipmentSlot slot : GEAR) {
            if (!held(dress, slot).isEmpty()) {
                continue;
            }
            ItemStack worn = decoy.equipment(slot);
            if (!ItemStack.matches(worn, stand.getItemBySlot(slot))) {
                stand.setItemSlot(slot, worn.copy());
            }
        }
        hold(stand, EquipmentSlot.MAINHAND, dress.mainHand());
        hold(stand, EquipmentSlot.OFFHAND, dress.offHand());
        look(stand, decoy);
        if (newTick) {
            double distance = Math.hypot(decoy.getX() - decoy.xo, decoy.getZ() - decoy.zo);
            StandSwing.step(stand, (float) Math.min(1.0D, distance * 4.0D));
            drawOn(stand);
        }
        return stand;
    }

    /** Counts a stand-in's item use down one tick, so a bow it draws pulls back as a player's does. */
    private static void drawOn(RemotePlayer stand) {
        if (!stand.isUsingItem()) {
            return;
        }
        UseItemAccess use = (UseItemAccess) stand;
        int remaining = use.adapt$useItemRemaining();
        if (remaining > 1) {
            use.adapt$setUseItemRemaining(remaining - 1);
        }
    }

    /** The synced look of the decoy a stand-in with this network id draws, or 0 for a plain stance. */
    public static int lookOf(int standId) {
        return LOOKS.getOrDefault(standId, 0);
    }

    private static void look(RemotePlayer stand, AdaptDecoy decoy) {
        int look = decoy.look();
        LOOKS.put(stand.getId(), look);
        int pose = DecoyLook.pose(look);
        boolean low = pose == DecoyLook.CROUCHING || pose == DecoyLook.CLINGING;
        stand.setShiftKeyDown(low);
        stand.setPose(pose == DecoyLook.FALLEN ? Pose.SLEEPING : low ? Pose.CROUCHING : Pose.STANDING);
        useHand(stand, DecoyLook.useHand(look));
        int swings = DecoyLook.swings(look);
        Integer seen = SEEN_SWINGS.put(decoy, swings);
        if (seen != null && seen != swings) {
            InteractionHand hand = DecoyLook.swingHand(look) == 2 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            StandSwing.start(stand, hand);
        }
        skin(stand, decoy);
    }

    // startUsingItem only sets the hand flags on the server. Drive the same synced data that a real remote
    // player receives, so the renderer sees both the selected hand and the running bow or shield timer.
    private static void useHand(RemotePlayer stand, int hand) {
        EntityDataAccessor<Byte> flags = UseItemAccess.adapt$livingFlags();
        byte old = stand.getEntityData().get(flags);
        int selected = hand == 2 ? 3 : hand == 1 ? 1 : 0;
        if ((old & 3) == selected) {
            return;
        }
        byte idle = (byte) (old & ~3);
        if ((old & 1) != 0) {
            stand.getEntityData().set(flags, idle);
        }
        if (selected != 0) {
            stand.getEntityData().set(flags, (byte) (idle | selected));
        }
    }

    /** Puts the tint and coat layers on the stand-in again whenever the decoy's tint or coat changes. */
    private static void skin(RemotePlayer stand, AdaptDecoy decoy) {
        int tint = decoy.tint();
        String coat = decoy.dress().coat();
        String skin = tint + "|" + coat;
        String seen = SEEN_SKINS.put(decoy, skin);
        boolean dressed = tint >= 0 || !coat.isEmpty();
        if (skin.equals(seen) && (!dressed || !LayerClient.layers(stand.getId()).isEmpty())) {
            return;
        }
        LayerClient.accept(new FxFrame.LayerClear(stand.getId(), TINT_LAYER));
        LayerClient.accept(new FxFrame.LayerClear(stand.getId(), COAT_LAYER));
        Id block = coat.isEmpty() ? null : Id.tryParse(coat);
        if (block != null) {
            LayerClient.accept(new FxFrame.Layer(stand.getId(), COAT_LAYER, 0, tint, block, 0,
                    LayerLook.coat()));
        } else if (tint >= 0) {
            LayerClient.accept(new FxFrame.Layer(stand.getId(), TINT_LAYER, 0, tint, null, 0,
                    LayerLook.tint(Id.minecraft("white_concrete"), 0xB0FFFFFF)));
        }
    }

    private static String held(DecoyDress dress, EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            return dress.mainHand();
        }
        return slot == EquipmentSlot.OFFHAND ? dress.offHand() : "";
    }

    private static void hold(RemotePlayer stand, EquipmentSlot slot, String item) {
        if (item.isEmpty()) {
            return;
        }
        Id id = Id.tryParse(item);
        Optional<Item> found = id == null ? Optional.empty()
            : BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(id));
        if (found.isPresent() && !stand.getItemBySlot(slot).is(found.get())) {
            stand.setItemSlot(slot, new ItemStack(found.get()));
        }
    }

    private static void follow(RemotePlayer stand, AdaptDecoy decoy) {
        stand.setPos(decoy.getX(), decoy.getY(), decoy.getZ());
        stand.xo = decoy.xo;
        stand.yo = decoy.yo;
        stand.zo = decoy.zo;
        stand.xOld = decoy.xOld;
        stand.yOld = decoy.yOld;
        stand.zOld = decoy.zOld;
        stand.setXRot(decoy.getXRot());
        stand.xRotO = decoy.xRotO;
        stand.setYRot(decoy.getYRot());
        stand.yRotO = decoy.yRotO;
        stand.yBodyRot = decoy.getYRot();
        stand.yBodyRotO = decoy.yRotO;
        stand.yHeadRot = decoy.getYRot();
        stand.yHeadRotO = decoy.yRotO;
        stand.tickCount = decoy.tickCount;
    }

    private static GameProfile profile(UUID owner) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(owner);
        return info != null ? info.getProfile() : new GameProfile(owner, "decoy");
    }
}
