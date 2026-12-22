/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.item.BoundEyeOfEnder;
import art.arcane.adapt.content.mutation.pairs.rift.RiftGateTimings;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class RiftGate extends SimpleAdaptation<RiftGate.Config> {
  public static final Id ID = Id.adapt("rift/gate");
  private static final String AMBIENT_STATUS = "rift-gate";
  public static final PlayerPreference<CommonPreferences.Toggle> CONFIRM_BIND = CommonPreferences.toggle("confirm-bind", Text.key("adapt.riftgate.preferences.preference_confirm_bind"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> CONFIRM_UNBIND = CommonPreferences.toggle("confirm-unbind", Text.key("adapt.riftgate.preferences.preference_confirm_unbind"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> COUNTDOWN = CommonPreferences.toggle("countdown", Text.key("adapt.riftgate.preferences.preference_countdown"), CommonPreferences.Toggle.OFF);

  public static final int CHANNEL_TICKS = 85;
  private static final int COOLDOWN_TICKS = 150;
  private static final long COOLDOWN_MILLIS = COOLDOWN_TICKS * 50L;

  /**
   * The gate rides on an ender eye, so its cooldown lives in the bound eye's
   * own group. A gate on cooldown must never gray out or block a plain ender
   * eye being used to locate a stronghold.
   */
  private static final Id ENDER_EYE = Id.minecraft("ender_eye");
  private static final Id LEVITATION = Id.minecraft("levitation");

  /**
   * The gate rides on an ender eye, so its cooldown lives in the bound eye's
   * own group. A gate on cooldown must never gray out or block a plain ender
   * eye being used to locate a stronghold.
   */
  private final ItemCooldowns gateCooldown = ItemCooldowns.forItem(BoundEyeOfEnder.ITEM).ownedBy(this);
  private final DataKey<byte[]> reservationKey;
  public final Map<UUID, GateChannel> pendingChannels = new ConcurrentHashMap<>();
  private static final double CHANNEL_DRIFT = 0.6D;
  private final Map<UUID, Channel> channels = new ConcurrentHashMap<>();

  public RiftGate() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_COOLDOWN_GROUPS, "no cooldown sweep on the item"));
    registerConfiguration(Config.class);
    registerItem(BoundEyeOfEnder.ITEM);
    registerGiveItem(Id.adapt("rift/bound_eye_of_ender"), () -> BoundEyeOfEnder.create(new BoundEyeOfEnder.Data(null)));
    reservationKey = DataKey.adapt("rift_gate_eye_reservation", DataCodecs.BYTE_ARRAY);
    setIcon(Id.minecraft("respawn_anchor"));
    setInterval(1322);
    if (getConfig().requireCraftedEye) {
      registerRecipe(RecipeSpec.shapeless(Id.adapt("rift-recall-gate"), List.of(Ingredient.of(Id.minecraft("ender_pearl")), Ingredient.of(Id.minecraft("amethyst_shard")),
              Ingredient.of(Id.minecraft("emerald"))), BoundEyeOfEnder.create(new BoundEyeOfEnder.Data(null))));
    }
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_pearl"))
        .key("challenge_rift_gate_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("ender_eye"))
            .key("challenge_rift_gate_50k_dist")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_rift_gate_100", "rift.gate.teleports", 100, 400);
    registerMilestone("challenge_rift_gate_50k_dist", "rift.gate.total-distance", 50000, 1500);
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    HudStatus.clearAmbient(player.player(), AMBIENT_STATUS);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONFIRM_BIND, CONFIRM_UNBIND, COUNTDOWN);
  }

  @Override
  protected void onRuntimeActivated() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> restoreReservedEye(player));
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.ITALIC + Text.key("adapt.rift.gate.warning").with("duration", channelTime())
        .withMarkup("danger", TextFormat.UNDERLINE + "" + TextFormat.RED + Text.key("adapt.rift.gate.lore1").resolve()).resolve());
  }

  @Override
  public String getDescription() {
    return (getConfig().requireCraftedEye ? Text.key("adapt.rift.gate.description") : Text.key("adapt.rift.gate.description_freehand"))
        .with("duration", channelTime()).resolve();
  }

  private static String channelTime() {
    return Format.duration(CHANNEL_TICKS * 50.0D, 2);
  }


  @ReceiveCancelledEvents
  @Handle
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    ItemRef hand = p.inventory().mainHand();
    ItemRef offHand = p.inventory().offHand();
    Loc location = e.clickedBlock() == null ? p.location() : e.clickedBlock().location();

    if (BlockClicks.opensBlock(e)) {
      if (isProtectedEye(hand) || (isProtectedEye(offHand) && e.hand() == Hand.OFF_HAND)) {
        e.setUseItem(UseResult.DENY);
      }
      return;
    }

    // Deny usage if the offhand contains a bindable item
    if (isProtectedEye(offHand) && e.hand() != null && e.hand() == Hand.OFF_HAND) {
      e.setCancelled(true);
      return;
    }

    if (!isEye(hand) || !isGateEye(hand)) {
      return;
    }

    if (!hasActiveAdaptation(p) || !gateCooldown.isReady(p, COOLDOWN_MILLIS)) {
      if (isProtectedEye(hand)) {
        e.setCancelled(true);
      }
      return;
    }

    if (BoundEyeOfEnder.ensureCooldownGroup(hand)) {
      p.inventory().setMainHand(hand);
    }

    if (e.clickedBlock() != null && e.useBlock() == UseResult.DENY) {
      if (isProtectedEye(hand)) {
        e.setCancelled(true);
      }
      return;
    }

    if (e.useItem() == UseResult.DENY) {
      return;
    }

    InteractAction action = e.action();
    if (action == InteractAction.LEFT_CLICK_BLOCK || action == InteractAction.LEFT_CLICK_AIR) {
      if (p.isSneaking()) {
        e.setCancelled(true);
        if (action == InteractAction.LEFT_CLICK_AIR && isBound(hand)) {
          unlinkEye(p);
        } else {
          linkEye(p, location);
        }
      } else if (getConfig().requireCraftedEye) {
        e.setCancelled(true);
      }
    } else if (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK) {
      if (isBound(hand)) {
        e.setCancelled(true);
        GateChannel before = pendingChannels.get(p.uuid());
        openEye(p);
        GateChannel started = pendingChannels.get(p.uuid());
        if (started != null && started != before && masterworked(p)) {
          RiftGateTimings.cut(p, getConfig().masterworkChannelShare);
        }
      } else if (getConfig().requireCraftedEye) {
        e.setCancelled(true);
      }
    }
  }

  private boolean isGateEye(ItemRef stack) {
    if (getConfig().requireCraftedEye) {
      return BoundEyeOfEnder.isBindableItem(stack);
    }
    return isEye(stack) && !Mutations.isTool(stack);
  }

  private boolean isProtectedEye(ItemRef stack) {
    if (getConfig().requireCraftedEye) {
      return BoundEyeOfEnder.isBindableItem(stack);
    }
    return isBound(stack);
  }


  private boolean isBound(ItemRef stack) {
    return isEye(stack) && BoundEyeOfEnder.isBound(stack);
  }

  /** A vanilla ender eye, or the registered Ocular Anchor modded servers hand out in its place. */
  private static boolean isEye(ItemRef stack) {
    return stack.type().equals(ENDER_EYE) || BoundEyeOfEnder.isBindableItem(stack);
  }

  private void unlinkEye(PlayerRef p) {
    if (preferenceEnabled(p, CONFIRM_UNBIND) && !confirm(p, "unbind", p.inventory().mainHand())) {
      return;
    }
    ItemRef hand = p.inventory().mainHand();
    ItemRef costUnit = hand.copyWithAmount(1);
    AtomicBoolean defaultConsumed = new AtomicBoolean();
    if (!payItemCost(p, "unlink", costUnit, 1, () -> {
      ItemRef current = p.inventory().mainHand();
      if (!isBound(current)) {
        return false;
      }
      decrementItemstack(current, p);
      defaultConsumed.set(true);
      return true;
    })) {
      return;
    }

    ItemRef eye = getConfig().requireCraftedEye
        ? BoundEyeOfEnder.create(new BoundEyeOfEnder.Data(null))
        : items().create(ENDER_EYE, 1);
    deliverTransformedEye(p, eye, defaultConsumed.get());
    cue(p.eyeLocation(), FxCue.of(RiftCues.GATE_CHANNEL), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 4, 0.2)
        .chord(Sounds.ENTITY_ENDER_EYE_DEATH, 0.5f, 1.4f, Sounds.BLOCK_BEACON_DEACTIVATE, 0.4f, 1.2f));
  }

  private void linkEye(PlayerRef p, Loc location) {
    if (preferenceEnabled(p, CONFIRM_BIND) && !confirm(p, "bind:" + location.world().uid() + ":" + location.blockX() + ":" + location.blockY() + ":" + location.blockZ(), p.inventory().mainHand())) {
      return;
    }
    ItemRef hand = p.inventory().mainHand();
    ItemRef costUnit = hand.copyWithAmount(1);
    AtomicBoolean defaultConsumed = new AtomicBoolean();
    if (!payItemCost(p, "bind", costUnit, 1, () -> {
      ItemRef current = p.inventory().mainHand();
      if (!isGateEye(current)) {
        return false;
      }
      decrementItemstack(current, p);
      defaultConsumed.set(true);
      return true;
    })) {
      return;
    }

    ItemRef eye = costUnit.copy();
    BoundEyeOfEnder.setData(eye, location);
    deliverTransformedEye(p, eye, defaultConsumed.get());

    Loc center = new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ()).add(0.5, 0.5, 0.5);
    cue(center, FxCue.of(RiftCues.ANCHOR), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter unused) -> {
      RiftCues.ringRig(this, center.add(0D, 0.5D, 0D), p, 1.2D, 0.5D);
      timeline(center, FxKind.AESTHETIC, p)
          .duration(8)
          .priority(FxPriority.TRANSITION)
          .cullRadius(24)
          .frame((fx, tick, progress) -> {
            if (tick % 2 == 0) {
              fx.particle(Particles.END_ROD, 1, 0, 2.0 - (2.0 * progress), 0, 0.02, 0);
            }
            if (tick == 0) {
              fx.chord(Sounds.ENTITY_ENDER_EYE_DEATH, 0.5f, 0.6f, Sounds.BLOCK_BEACON_POWER_SELECT, 0.4f, 1.2f);
            }
          })
          .start();
    });
  }


  private void openEye(PlayerRef p) {
    Loc destination = BoundEyeOfEnder.getLocation(p.inventory().mainHand());
    if (destination == null) {
      return;
    }

    if (!getConfig().consumeOnUse && !gateCooldown.isReady(p, COOLDOWN_MILLIS)) {
      RiftCues.playOr(this, p.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION,
          FxKind.FUNCTIONAL, p, () -> timeline(p, FxKind.FUNCTIONAL, p)
          .duration(3)
          .priority(FxPriority.TRANSITION)
          .frame((fx, tick, progress) -> {
            if (tick == 0) {
              fx.burst(Particles.SMOKE, 3, 0.2).sound(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.6f, 0.8f);
            }
            if (tick == 2) {
              fx.sound(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.5f, 0.5f);
            }
          })
          .start());
      return;
    }
    GateChannel channel = new GateChannel(
        p.uuid(),
        destination,
        new AtomicReference<>(),
        System.currentTimeMillis(),
        new AtomicLong(CHANNEL_TICKS * 50L)
    );
    if (pendingChannels.putIfAbsent(p.uuid(), channel) != null) {
      return;
    }

    // The channel commits its full cost up front: the eye leaves the inventory and the cooldown
    // burns before any levitation is granted. Stowing or dropping the eye mid-channel used to
    // abort the end-of-channel check for free, turning the channel into an infinite float loop.
    if (getConfig().consumeOnUse) {
      GateReservation reservation = reserveGateEye(p, channel.destination());
      if (reservation == null) {
        pendingChannels.remove(p.uuid(), channel);
        return;
      }
      channel.reservation().set(reservation);
    }
    gateCooldown.mark(p, COOLDOWN_MILLIS);
    showCountdown(p, channel);
    if (RiftDoorway.available()) {
      openDoorway(p, channel);
      return;
    }

    p.addEffect(EffectInstance.of(LEVITATION, 85, 0).withAmbient(true).withParticles(false).withIcon(false));
    cue(destination, FxCue.of(RiftCues.GATE_CHANNEL), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .chord(Sounds.BLOCK_LODESTONE_PLACE, 1f, 0.8f, Sounds.BLOCK_BELL_RESONATE, 0.7f, 0.9f));

    channelFx(this, p, 80);

    if (!AdaptApi.scheduler().runEntity(p, () -> authorizeAndTeleport(p, channel), CHANNEL_TICKS)) {
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_FAILED, false);
    }
  }

  /**
   * The gate where doorways can stand: no levitation, a doorway that forms at the player and at the
   * bound spot over the channel and then stands open. The player walks through, and their pets and party may follow
   * while it is open; the eye is spent once anyone crosses, and a doorway nobody used closes and refunds it.
   */
  private void openDoorway(PlayerRef p, GateChannel channel) {
    Vec3 facing = p.location().direction().withY(0D);
    Loc near = facing.lengthSquared() > 1.0E-6D ? p.location().add(facing.normalize().multiply(1.5D)) : p.location();
    RiftDoorway doorway = RiftDoorway.open(p, near, channel.destination(), CHANNEL_TICKS,
        Math.max(20, getConfig().doorwayOpenTicks),
        (EntityRef follower) -> follower instanceof PlayerRef || isProtectedFriendlyOwned(p.uuid(), follower),
        (PlayerRef caster) -> authorizeAndTeleport(caster, channel, true),
        () -> AdaptApi.scheduler().runEntity(p, () -> {
          GateReservation reservation = channel.reservation().get();
          boolean ferried = reservation != null && reservation.settled().get();
          abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_ABORTED, !ferried);
        }),
        () -> settleGateReservation(p, channel.reservation().get()));
    if (doorway == null) {
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_FAILED, true);
    }
  }

  private void showCountdown(PlayerRef player, GateChannel channel) {
    long channelMillis = channel.lengthMillis().get();
    long leftMillis = channel.startedAtMillis() + channelMillis - System.currentTimeMillis();
    if (leftMillis <= 0L || pendingChannels.get(player.uuid()) != channel || !player.isOnline()) {
      HudStatus.clearAmbient(player, AMBIENT_STATUS);
      HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
      return;
    }
    if (preferenceEnabled(player, COUNTDOWN)) {
      if (!HudStatus.duration(player.uuid(), this, channel.startedAtMillis(), channelMillis)) {
        HudStatus.ambient(player, AMBIENT_STATUS,
            Text.key("adapt.riftgate.preferences.preference_countdown_text").withMarkup("seconds", String.valueOf((leftMillis + 999L) / 1000L)).resolve());
      }
    }
    AdaptApi.scheduler().runEntity(player, () -> showCountdown(player, channel), (int) Math.max(1L, Math.min(20L, leftMillis / 50L)));
  }

  /** Redraws the countdown of a channel that was just cut. */
  public void refreshCountdown(PlayerRef player, GateChannel channel) {
    if (preferenceEnabled(player, COUNTDOWN)) {
      HudStatus.duration(player.uuid(), this, channel.startedAtMillis(), channel.lengthMillis().get());
    }
  }

  public void authorizeAndTeleport(PlayerRef p, GateChannel channel) {
    authorizeAndTeleport(p, channel, false);
  }

  /** Ends the channel with the jump; {@code throughDoorway} lets a carried vehicle cross with its rider. */
  private void authorizeAndTeleport(PlayerRef p, GateChannel channel, boolean throughDoorway) {
    if (!isAuthorizedAfterChannel(p, channel)) {
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_ABORTED, true);
      return;
    }

    Loc origin = p.location();
    Loc destination = Integrations.announceTeleport(p, this, origin, channel.destination()).orElse(null);
    if (destination == null) {
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_ABORTED, false);
      return;
    }

    CompletableFuture<Boolean> teleport;
    try {
      teleport = throughDoorway ? RiftDoorway.move(p, channel.destination())
          : p.teleport(channel.destination(), TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("RiftGate failed", error);
      AdaptApi.log().error("Rift Gate could not start a teleport for " + channel.playerId() + ".", null);
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_FAILED, true);
      return;
    }
    if (teleport == null) {
      abortGateChannel(p, channel, AbilityRefundReason.ACTIVATION_FAILED, true);
      return;
    }
    teleport.whenComplete((Boolean success, Throwable failure) -> completeGateTeleport(p, channel, origin, success, failure));
  }

  /**
   * The eye was reserved and the cooldown marked when the channel started, so the end of the
   * channel only re-checks what can genuinely change mid-channel. Deliberately no inventory or
   * cooldown checks: the hand no longer holds the reserved eye, and consulting the cooldown the
   * channel itself just marked would abort every teleport.
   */
  private boolean isAuthorizedAfterChannel(PlayerRef p, GateChannel channel) {
    return pendingChannels.get(channel.playerId()) == channel
        && p.isOnline()
        && getActiveLevel(p) > 0;
  }

  private GateReservation reserveGateEye(PlayerRef p, Loc destination) {
    ItemRef hand = p.inventory().mainHand();
    if (!isBound(hand) || !isSameBlock(BoundEyeOfEnder.getLocation(hand), destination)) {
      return null;
    }
    ItemRef unit = hand.copyWithAmount(1);
    AtomicReference<ItemRef> defaultItem = new AtomicReference<>();
    AbilityCharge charge = payItemCostDeferred(p, "teleport", unit, 1, () -> {
      ItemRef current = p.inventory().mainHand();
      if (!isBound(current) || !isSameBlock(BoundEyeOfEnder.getLocation(current), destination)) {
        return false;
      }
      ItemRef reserved = current.copyWithAmount(1);
      try {
        decrementItemstack(current, p);
        p.data().set(reservationKey, items().serialize(reserved));
        defaultItem.set(reserved);
        return true;
      } catch (RuntimeException error) {
        deliverExactItem(p, reserved);
        p.data().remove(reservationKey);
        AdaptApi.log().error("RiftGate failed", error);
        return false;
      }
    });
    if (!charge.allowed()) {
      ItemRef consumed = defaultItem.get();
      if (consumed != null) {
        deliverExactItem(p, consumed);
        p.data().remove(reservationKey);
      }
      return null;
    }
    return new GateReservation(charge, defaultItem.get(), new AtomicBoolean(), new AtomicBoolean());
  }

  private void completeGateTeleport(PlayerRef p, GateChannel channel, Loc origin,
                                    Boolean success, Throwable failure) {
    if (failure != null) {
      AdaptApi.log().error("RiftGate failed", failure);
      AdaptApi.log().error("Rift Gate teleport failed for " + channel.playerId() + ".", null);
    }
    if (!AdaptApi.scheduler().runEntity(p, () -> finishGateTeleportOwned(p, channel, origin, success, failure))) {
      if (pendingChannels.remove(channel.playerId(), channel)) {
        releaseProviderReservation(channel.reservation().get(), AbilityRefundReason.ACTIVATION_FAILED);
      }
    }
  }

  private void finishGateTeleportOwned(PlayerRef p, GateChannel channel, Loc origin,
                                       Boolean success, Throwable failure) {
    if (!pendingChannels.remove(channel.playerId(), channel)) {
      return;
    }
    GateReservation reservation = channel.reservation().get();
    if (!successfulTeleport(success, failure, p.isOnline())) {
      refundGateReservation(p, reservation, AbilityRefundReason.ACTIVATION_FAILED);
      clearChannelEffects(p);
      showGateFailure(p);
      return;
    }
    if (!settleGateReservation(p, reservation)) {
      clearChannelEffects(p);
      showGateFailure(p);
      return;
    }

    if (getActiveSiblingLevel(p, Id.adapt("rift/resist")) > 0) {
      RiftResist.riftResistStackAdd(this, p, COOLDOWN_TICKS, 3);
    }
    if (getConfig().consumeOnUse) {
      xp(p, 75);
    }
    Loc actualDestination = p.location();
    addStat(p, "rift.teleports", 1);
    addStat(p, "rift.gate.teleports", 1);
    if (origin.sameWorld(actualDestination)) {
      addStat(p, "rift.gate.total-distance", (int) origin.distance(actualDestination));
    }
    arrivalFx(this, p, origin, actualDestination);
  }

  /**
   * A gate channel outside the eye flow: the channel visuals for {@code ticks}, then {@code done}; moving off the
   * spot, taking damage or leaving runs {@code broken} instead. A new channel breaks the player's last one.
   */
  public void channel(PlayerRef player, int ticks, Runnable done, Runnable broken) {
    Channel previous = channels.get(player.uuid());
    if (previous != null) {
      breakChannel(player.uuid(), previous);
    }
    int length = Math.max(1, ticks);
    Channel channel = new Channel(player.location(), channelFx(this, player, length), done, broken);
    channels.put(player.uuid(), channel);
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      if (channels.remove(player.uuid(), channel)) {
        channel.done().run();
      }
    }, length)) {
      breakChannel(player.uuid(), channel);
    }
  }

  private void breakChannel(UUID player, Channel channel) {
    if (channels.remove(player, channel)) {
      channel.fx().cancel();
      channel.broken().run();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent event) {
    Channel channel = channels.get(event.player().uuid());
    if (channel != null && (!channel.origin().sameWorld(event.to())
        || channel.origin().distanceSquared(event.to()) > CHANNEL_DRIFT * CHANNEL_DRIFT)) {
      breakChannel(event.player().uuid(), channel);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent event) {
    Channel channel = event.entity() instanceof PlayerRef player ? channels.get(player.uuid()) : null;
    if (channel != null && !event.isCancelled()) {
      breakChannel(event.entity().uuid(), channel);
    }
  }

  private record Channel(Loc origin, FxTimeline fx, Runnable done, Runnable broken) {
  }

  /** The closing ring and rising coil around a player channelling a gate for {@code ticks}, over the floor tear they rise from. */
  public static FxTimeline channelFx(Adaptation<?> owner, PlayerRef p, int ticks) {
    FxTimeline sounds = FxTimeline.follow(owner, p, FxKind.FUNCTIONAL, p)
        .duration(ticks)
        .priority(FxPriority.TRANSITION)
        .cullRadius(32);
    RiftCharge charge = RiftCharge.start(owner, p, ticks, sounds);
    sounds.frame((fx, tick, progress) -> {
      charge.follow(tick);
      if (tick % 16 == 0) {
        fx.sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5f, (float) (0.6 + (progress * 0.8)));
      }
      charge.casterSparks(fx, tick);
    });
    charge.start();
    return charge;
  }

  /** The portal burst where a gate trip left and the ring where it arrived. */
  public static void arrivalFx(Adaptation<?> owner, PlayerRef p, Loc origin, Loc destination) {
    RiftCues.play(owner, origin, RiftCues.GATE_CHANNEL, FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 16, 0, 1.0, 0, 0.25, 0.05)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7f, 0.8f));
    Fx.cue(owner, destination, new FxCue(RiftCues.ARRIVAL, RiftCues.facing(p.eyeLocation().direction())),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.3f);
          RiftCues.ringRig(owner, destination, p, 0.3D, 1.6D);
        });
  }

  /** Spends the reserved eye; true when it is spent, now or by an earlier crossing. */
  private boolean settleGateReservation(PlayerRef p, GateReservation reservation) {
    if (reservation == null || reservation.settled().get()) {
      return true;
    }
    if (!reservation.resolved().compareAndSet(false, true)) {
      return false;
    }
    boolean settled = settleCost(reservation.charge().activationId());
    if (!acceptSettlement(
        reservation.defaultItem() != null,
        reservation.charge().defaultCostSuppressed(),
        settled
    )) {
      AdaptApi.log().warn("Rift Gate could not settle the deferred provider cost for " + p.uuid() + ".");
      return false;
    }
    if (reservation.defaultItem() != null) {
      p.data().remove(reservationKey);
    }
    reservation.settled().set(true);
    return true;
  }

  private void abortGateChannel(PlayerRef p, GateChannel channel, AbilityRefundReason reason, boolean feedback) {
    if (!pendingChannels.remove(channel.playerId(), channel)) {
      return;
    }
    refundGateReservation(p, channel.reservation().get(), reason);
    clearChannelEffects(p);
    if (feedback) {
      showGateFailure(p);
    }
  }

  private void refundGateReservation(PlayerRef p, GateReservation reservation, AbilityRefundReason reason) {
    ItemRef item = releaseProviderReservation(reservation, reason);
    if (item == null) {
      return;
    }
    try {
      deliverExactItem(p, item);
      p.data().remove(reservationKey);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Rift Gate could not return a reserved gate eye to " + p.uuid() + ".", null);
      AdaptApi.log().error("RiftGate failed", error);
    }
  }

  private ItemRef releaseProviderReservation(GateReservation reservation, AbilityRefundReason reason) {
    if (reservation == null || !reservation.resolved().compareAndSet(false, true)) {
      return null;
    }
    boolean refunded = refundCost(reservation.charge().activationId(), reason);
    if (reservation.charge().defaultCostSuppressed() && !refunded) {
      AdaptApi.log().warn("Rift Gate could not resolve the deferred provider cost for "
          + reservation.charge().activationId() + ".");
    }
    return reservation.defaultItem();
  }

  private void clearChannelEffects(PlayerRef p) {
    EffectInstance levitation = p.effect(LEVITATION);
    if (isOwnedChannelEffect(levitation, 0, 85)) {
      p.removeEffect(LEVITATION);
    }
  }

  private void showGateFailure(PlayerRef p) {
    if (!p.isOnline()) {
      return;
    }
    failureFx(this, p);
  }

  /** The puff and low note of a gate trip that did not happen. */
  public static void failureFx(Adaptation<?> owner, PlayerRef p) {
    Fx.cue(owner, p.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 3, 0.2)
        .sound(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.6f, 0.8f));
  }

  @Handle
  public void on(PlayerQuitEvent event) {
    Channel external = channels.get(event.player().uuid());
    if (external != null) {
      breakChannel(event.player().uuid(), external);
    }
    GateChannel channel = pendingChannels.remove(event.player().uuid());
    if (channel != null) {
      refundGateReservation(event.player(), channel.reservation().get(), AbilityRefundReason.PLAYER_LEFT);
      clearChannelEffects(event.player());
    }
  }

  @Handle
  public void on(PlayerJoinEvent event) {
    restoreReservedEye(event.player());
  }

  private void restoreReservedEye(PlayerRef p) {
    byte[] serialized = p.data().get(reservationKey);
    if (serialized == null || serialized.length == 0) {
      return;
    }
    try {
      deliverExactItem(p, items().deserialize(serialized));
      p.data().remove(reservationKey);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Rift Gate could not recover a reserved gate eye for " + p.uuid() + ".", null);
      AdaptApi.log().error("RiftGate failed", error);
    }
  }

  @Override
  public void unregister() {
    List<GateChannel> channels = new ArrayList<>(pendingChannels.values());
    pendingChannels.clear();
    for (GateChannel channel : channels) {
      PlayerRef player = AdaptApi.platform().host().player(channel.playerId());
      if (player != null && player.isOnline()) {
        if (!AdaptApi.scheduler().runEntity(player, () -> {
          refundGateReservation(
              player,
              channel.reservation().get(),
              AbilityRefundReason.ADAPTATION_DISABLED
          );
          clearChannelEffects(player);
        })) {
          releaseProviderReservation(
              channel.reservation().get(),
              AbilityRefundReason.ADAPTATION_DISABLED
          );
        }
      } else {
        releaseProviderReservation(
            channel.reservation().get(),
            AbilityRefundReason.ADAPTATION_DISABLED
        );
      }
    }
    super.unregister();
  }

  static boolean successfulTeleport(Boolean success, Throwable failure, boolean online) {
    return failure == null && Boolean.TRUE.equals(success) && online;
  }

  static boolean acceptSettlement(boolean defaultConsumed, boolean defaultCostSuppressed, boolean settled) {
    return defaultConsumed || !defaultCostSuppressed || settled;
  }

  public static boolean isOwnedChannelEffect(EffectInstance effect, int amplifier, int maximumDuration) {
    return effect != null
        && effect.amplifier() == amplifier
        && effect.durationTicks() <= maximumDuration
        && effect.ambient()
        && !effect.particles()
        && !effect.icon();
  }

  private void deliverTransformedEye(PlayerRef p, ItemRef eye, boolean defaultConsumed) {
    ItemRef hand = p.inventory().mainHand();
    if (shouldReplaceTransformedEye(defaultConsumed, hand == null || hand.type().isAir())) {
      p.inventory().setMainHand(eye);
      return;
    }
    deliverExactItem(p, eye);
  }

  static boolean shouldReplaceTransformedEye(boolean defaultConsumed, boolean handEmpty) {
    return defaultConsumed && handEmpty;
  }

  static void deliverExactItem(PlayerRef p, ItemRef item) {
    for (ItemRef leftover : p.inventory().addItem(item)) {
      p.world().dropItemNaturally(p.location().position(), leftover);
    }
  }

  private boolean isSameBlock(Loc a, Loc b) {
    return a != null
        && b != null
        && a.sameWorld(b)
        && a.blockX() == b.blockX()
        && a.blockY() == b.blockY()
        && a.blockZ() == b.blockZ();
  }

  public record GateChannel(
      UUID playerId,
      Loc destination,
      AtomicReference<GateReservation> reservation,
      long startedAtMillis,
      AtomicLong lengthMillis
  ) {
    /** Cuts the channel to {@code ticks} from its start, as shown by the countdown. */
    public void shorten(int ticks) {
      lengthMillis.accumulateAndGet(Math.max(50L, ticks * 50L), Math::min);
    }
  }

  private record GateReservation(
      AbilityCharge charge,
      ItemRef defaultItem,
      AtomicBoolean resolved,
      AtomicBoolean settled
  ) {
  }



  @ConfigDescription("Craft a gate item to teleport to a marked location.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Consume On Use for the Rift Gate adaptation.", impact = "True enables this behavior and false disables it.")
    boolean consumeOnUse = true;
    @ConfigDoc(value = "Requires crafting the recall gate eye before it can be bound.", impact = "False lets any plain Eye of Ender bind with sneak-left-click and removes the crafting recipe; recipe availability changes apply after a restart.")
    boolean requireCraftedEye = true;
    @ConfigDoc(value = "Ticks a gate doorway stands open after its channel, where doorways can stand.", impact = "Higher values give the player and followers longer to walk through.")
    int doorwayOpenTicks = 200;
    @ConfigDoc(value = "Share of the channel a masterworked gate keeps.", impact = "Lower values make a masterworked gate channel shorter.")
    double masterworkChannelShare = 0.5;

    public Config() {
      baseCost = 8;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 8;
    }
  }
}
