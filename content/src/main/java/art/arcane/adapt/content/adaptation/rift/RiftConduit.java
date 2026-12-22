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
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.item.RegisteredItems;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.xp.ItemTransferXp;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.Chunks;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

public class RiftConduit extends SimpleAdaptation<RiftConduit.Config> {
  public static final Id ID = Id.adapt("rift/conduit");
  public static final PlayerPreference<CommonPreferences.Toggle> LINKING = CommonPreferences.toggle("linking", Text.key("adapt.riftconduit.preferences.preference_linking"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> FLOW = CommonPreferences.toggle("flow", Text.key("adapt.riftconduit.preferences.preference_flow"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<Items> ITEMS = PlayerPreference.of("items", Items.class, Items.ALL, List.of(
          new PlayerPreference.Choice<>(Items.ALL, Text.key("adapt.riftconduit.preferences.preference_items_all"), Id.minecraft("hopper"), 1),
          new PlayerPreference.Choice<>(Items.BLOCKS, Text.key("adapt.riftconduit.preferences.preference_items_blocks"), Id.minecraft("stone"), 1),
          new PlayerPreference.Choice<>(Items.FOOD, Text.key("adapt.riftconduit.preferences.preference_items_food"), Id.minecraft("bread"), 1))).labelled(Text.key("adapt.riftconduit.preferences.preference_items"));

  static final int HARD_MAX_FLOW_ITEMS = 1152;
  static final double HARD_MAX_RANGE = 512D;
  static final int FLOW_DELIVERY_TIMEOUT_TICKS = 100;
  static final int BIND_TIMEOUT_TICKS = 400;
  static final String TAGLOCK_LOC_KEY_NAME = "rift_conduit_taglock_loc";
  static final String TAGLOCK_ID_KEY_NAME = "rift_conduit_taglock_id";

  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final double LOOK_RANGE = 6D;
  private static final int LOOK_THREAD_TICKS = 14;
  private static final Pattern WORLD_NAMESPACE = Pattern.compile("[a-z0-9._-]+");
  private static final Pattern WORLD_PATH = Pattern.compile("[a-z0-9/._-]+");
  private static final int MAX_REMEMBERED_ENDPOINTS = 64;

  public final DataKey<String> ownerKey;
  private final DataKey<String> partnerKey;
  private final DataKey<String> linkKey;
  private final DataKey<String> taglockLocKey;
  private final DataKey<String> taglockIdKey;
  private final DataKey<byte[]> reservationKey;
  private final DataKey<List<String>> boundKey;
  private final Map<UUID, BindOperation> pendingBinds = new ConcurrentHashMap<>();
  private final Set<EndpointKey> bindingEndpoints = ConcurrentHashMap.newKeySet();
  private final Set<EndpointKey> pendingHopperFlows = ConcurrentHashMap.newKeySet();

  public RiftConduit() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("conduit"));
    setInterval(500);
    ownerKey = DataKey.adapt("rift_conduit_owner", DataCodecs.STRING);
    partnerKey = DataKey.adapt("rift_conduit_partner", DataCodecs.STRING);
    linkKey = DataKey.adapt("rift_conduit_link", DataCodecs.STRING);
    taglockLocKey = DataKey.adapt(TAGLOCK_LOC_KEY_NAME, DataCodecs.STRING);
    taglockIdKey = DataKey.adapt(TAGLOCK_ID_KEY_NAME, DataCodecs.STRING);
    reservationKey = DataKey.adapt("rift_conduit_taglock_reservation", DataCodecs.BYTE_ARRAY);
    boundKey = DataKey.adapt("rift_conduit_bound", DataCodecs.STRING_LIST);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_pearl"))
        .key("challenge_rift_conduit_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("conduit"))
            .key("challenge_rift_conduit_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_rift_conduit_10", "rift.conduit.links-formed", 10, 500);
    registerMilestone("challenge_rift_conduit_10k", "rift.conduit.items-flowed", 10000, 1500);
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private static boolean acceptsItem(Items selection, Id type) {
    return switch (selection) {
      case ALL -> true;
      case BLOCKS -> items().isBlock(type);
      case FOOD -> items().isEdible(type);
    };
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, LINKING, FLOW, ITEMS);
  }

  @Override
  protected void onRuntimeActivated() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> restoreReservedTaglock(player));
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getThroughput(level), 1);
    statLore(v, Format.f(getRange(level), 0), 2);
    if (isCrossDimension(level)) {
      v.addLore(TextFormat.LIGHT_PURPLE + "+ " + Text.key("adapt.rift.conduit.lore3").resolve());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) {
      return;
    }

    PlayerRef p = e.player();
    if (e.hand() != Hand.MAIN_HAND) {
      if (e.hand() == Hand.OFF_HAND && isConduitTaglock(p.inventory().offHand())) {
        if (BlockClicks.opensBlock(e)) {
          e.setUseItem(UseResult.DENY);
        } else {
          e.setCancelled(true);
        }
      }
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    if (!RegisteredItems.baseOrRegistered(hand, RiftDeclarations.CONDUIT_TAGLOCK)) {
      return;
    }

    boolean taglock = isConduitTaglock(hand);
    if (taglock && !UseDebounce.mayUse(e)) {
      e.setCancelled(true);
      return;
    }

    int level = getActiveLevel(p);
    boolean learned = level > 0 && preferenceEnabled(p, LINKING);
    BlockRef clicked = e.clickedBlock();
    boolean container = learned && clicked != null && isConduitContainer(clicked);
    boolean blockUseDenied = clicked != null && e.useBlock() == UseResult.DENY;

    switch (resolveGesture(taglock, learned, p.isSneaking(), container,
        !taglock && RiftPearls.isPlainPearl(hand))) {
      case IGNORE -> {
      }
      case CANCEL_ONLY -> {
        if (BlockClicks.opensBlock(e)) {
          e.setUseItem(UseResult.DENY);
        } else {
          e.setCancelled(true);
        }
      }
      case NEED_CONTAINER -> {
        if (BlockClicks.opensBlock(e)) {
          e.setUseItem(UseResult.DENY);
          return;
        }
        e.setCancelled(true);
        p.sendMessage(TextFormat.GRAY + Text.key("adapt.rift.conduit.msg_need_container").resolve());
        cue(p.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
            (FxEmitter cueFx) -> cueFx
            .burst(Particles.SMOKE, 2, 0.15)
            .sound(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.5f, 0.7f));
      }
      case BIND -> {
        e.setCancelled(true);
        if (blockUseDenied
            || !canInteract(p, clicked.location())
            || !canAccessContainer(p, clicked)) {
          failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
          return;
        }
        // Consuming the taglock swaps the held item inside the gesture, which
        // breaks the client-prediction dedup and re-fires this interact, so the
        // refire must not double-act on a refund.
        UseDebounce.bound(e);
        completeBind(p, level, hand, clicked.location());
      }
      case CAPTURE -> {
        e.setCancelled(true);
        if (!blockUseDenied
            && canInteract(p, clicked.location())
            && canAccessContainer(p, clicked) && beginCapture(p, hand, clicked.location())) {
          UseDebounce.bound(e);
        }
      }
    }
  }

  /**
   * Gesture table for an ender pearl right-click in the main hand. Taglocks stay
   * inert for players without the adaptation, which means cancelled rather than
   * thrown. The caller separately honors block-use denial and container access.
   */
  static ConduitGesture resolveGesture(boolean taglock, boolean learned, boolean sneaking,
                                       boolean container, boolean plainPearl) {
    if (!learned) {
      return taglock ? ConduitGesture.CANCEL_ONLY : ConduitGesture.IGNORE;
    }
    if (taglock) {
      return container ? ConduitGesture.BIND : ConduitGesture.NEED_CONTAINER;
    }
    return sneaking && container && plainPearl ? ConduitGesture.CAPTURE : ConduitGesture.IGNORE;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    PlayerRef p = e.player();
    List<Loc> sources = resolveFlowSources(p);
    if (sources.isEmpty()) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (!preferenceEnabled(p, FLOW)) {
      return;
    }
    Items selection = preference(p, ITEMS);
    UUID closingPlayerId = p.uuid();
    int throughput = getThroughput(level);
    double xpPerFlow = getConfig().xpPerFlow;
    for (Loc sourceLoc : sources) {
      AdaptApi.scheduler().runAt(sourceLoc, () -> flowFromSource(p, sourceLoc, throughput, xpPerFlow, closingPlayerId, selection, true), 1);
    }
  }

  /**
   * Masterworked: a hopper feeding a container linked by an online owner flows it to its partner shortly after, as a
   * close would. Hopper flows grant no XP and no stats, and one flow per container is pending at a time.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryMoveItemEvent e) {
    BlockRef destination = e.destinationBlock();
    if (destination == null) {
      return;
    }
    List<BlockRef> halves = destination.containerHalves();
    for (BlockRef half : halves.isEmpty() ? List.of(destination) : halves) {
      scheduleHopperFlow(half);
    }
  }

  private void scheduleHopperFlow(BlockRef container) {
    DataHolder data = container.blockEntityData();
    String owner = data == null ? null : data.get(ownerKey);
    UUID ownerId = owner == null ? null : parseUuid(owner);
    PlayerRef p = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (p == null || !p.isOnline() || !masterworked(p) || !preferenceEnabled(p, FLOW)) {
      return;
    }
    int level = getActiveLevel(p);
    Loc sourceLoc = blockLocation(container.location());
    EndpointKey key = endpointKey(sourceLoc);
    if (level <= 0 || !pendingHopperFlows.add(key)) {
      return;
    }
    int throughput = getThroughput(level);
    Items selection = preference(p, ITEMS);
    if (!AdaptApi.scheduler().runAt(sourceLoc, () -> {
      pendingHopperFlows.remove(key);
      flowFromSource(p, sourceLoc, throughput, 0D, ownerId, selection, false);
    }, Math.max(1, getConfig().masterworkHopperFlowDelayTicks))) {
      pendingHopperFlows.remove(key);
    }
  }

  /**
   * A double chest reports a midpoint location, so flooring it only ever hits
   * one half and links written on the other half never flow. Resolve both
   * halves from the open container instead.
   */
  private List<Loc> resolveFlowSources(PlayerRef player) {
    Optional<BlockRef> holder = player.openContainerBlock();
    if (holder.isPresent()) {
      List<BlockRef> halves = holder.get().containerHalves();
      if (!halves.isEmpty()) {
        List<Loc> sides = new ArrayList<>(halves.size());
        for (BlockRef half : halves) {
          sides.add(half.location());
        }
        return sides;
      }
    }

    Loc loc = player.openMenuLocation();
    return loc == null ? List.of() : List.of(blockLocation(loc));
  }

  private boolean beginCapture(PlayerRef p, ItemRef hand, Loc clicked) {
    Loc loc = blockLocation(clicked);
    String linkId = UUID.randomUUID().toString();
    ItemRef taglock = makeTaglock(loc, linkId);
    ItemRef costUnit = hand.copyWithAmount(1);
    AtomicBoolean defaultConsumed = new AtomicBoolean();
    if (!payItemCost(p, "capture", costUnit, 1, () -> {
      ItemRef current = p.inventory().mainHand();
      if (!RiftPearls.isPlainPearl(current)) {
        return false;
      }
      decrementItemstack(current, p);
      defaultConsumed.set(true);
      return true;
    })) {
      AdaptApi.log().verbose("Rift Conduit capture cost was refused for " + p.uuid() + ".");
      return false;
    }

    deliverCreatedTaglock(p, taglock, defaultConsumed.get());

    cue(loc.add(0.5, 0.5, 0.5), new FxCue(RiftCues.CONDUIT, RiftCues.facing(p.eyeLocation().direction())),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.END_ROD, 3, 0, 0.6, 0, 0.05, 0.02)
              .chord(Sounds.BLOCK_BEACON_POWER_SELECT, 0.5f, 1.2f, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, 1.5f);
          RiftCues.ringRig(this, loc.add(0.5, 1.0, 0.5), p, 1.1D, 0.5D);
        });
    p.sendMessage(TextFormat.LIGHT_PURPLE + Text.key("adapt.rift.conduit.msg_captured").resolve());
    return true;
  }

  private void completeBind(PlayerRef p, int level, ItemRef taglock, Loc clicked) {
    ConduitLocation stored = decodeLocation(getTaglockLocation(taglock));
    String linkId = getTaglockLinkId(taglock);
    if (stored == null || linkId == null) {
      failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
      return;
    }

    WorldRef aWorld = resolveWorld(stored.worldKey());
    if (aWorld == null) {
      failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
      return;
    }

    Loc aLoc = new Loc(aWorld, stored.x(), stored.y(), stored.z());
    Loc bLoc = blockLocation(clicked);
    if (sameBlock(aLoc, bLoc)) {
      failBind(p, Text.key("adapt.rift.conduit.msg_same"));
      return;
    }

    if (!isCrossDimension(level)) {
      if (!aWorld.equals(bLoc.world())) {
        failBind(p, Text.key("adapt.rift.conduit.msg_range"));
        return;
      }
      double range = getRange(level);
      if (aLoc.distanceSquared(bLoc) > range * range) {
        failBind(p, Text.key("adapt.rift.conduit.msg_range"));
        return;
      }
    }

    if (pendingBinds.containsKey(p.uuid())) {
      AdaptApi.log().verbose("Rift Conduit ignored a bind for " + p.uuid() + ": one is already in flight.");
      return;
    }
    if (!reserveEndpoints(aLoc, bLoc)) {
      failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
      return;
    }
    BindReservation reservation = reserveTaglock(p, linkId);
    if (reservation == null) {
      releaseEndpoints(aLoc, bLoc);
      AdaptApi.log().verbose("Rift Conduit could not reserve the taglock for " + p.uuid() + ".");
      failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
      return;
    }
    BindOperation operation = new BindOperation(
        p,
        p.uuid(),
        aLoc,
        bLoc,
        linkId,
        reservation,
        new AtomicReference<>(),
        new AtomicReference<>(),
        new AtomicBoolean()
    );
    if (pendingBinds.putIfAbsent(operation.playerId(), operation) != null) {
      refundBindReservation(p, reservation, AbilityRefundReason.ACTIVATION_ABORTED);
      releaseEndpoints(aLoc, bLoc);
      return;
    }
    loadBindRegion(
        aLoc,
        () -> writeSourceThenPartner(operation),
        () -> failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.ACTIVATION_FAILED, true)
    );
    if (!AdaptApi.scheduler().runEntity(p, () -> failBindOperation(
        operation,
        Text.key("adapt.rift.conduit.msg_stale"),
        AbilityRefundReason.EXPIRED,
        true
    ), BIND_TIMEOUT_TICKS)) {
      failBindOperation(
          operation,
          Text.key("adapt.rift.conduit.msg_stale"),
          AbilityRefundReason.ACTIVATION_FAILED,
          true
      );
    }
  }

  private void writeSourceThenPartner(BindOperation operation) {
    synchronized (operation) {
      if (!isCurrentBind(operation)) {
        return;
      }
      BlockRef aContainer = blockAt(operation.source());
      if (aContainer.container() == null || !canUseContainer(operation.player(), aContainer)) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.TARGET_LOST, true);
        return;
      }

      operation.sourceSnapshot().set(snapshotLink(aContainer));
      if (!writeLink(aContainer, operation.partner(), operation.linkId(), operation.player().uuid())) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.ACTIVATION_FAILED, true);
        return;
      }
      loadBindRegion(
          operation.partner(),
          () -> finishBind(operation),
          () -> failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
              AbilityRefundReason.ACTIVATION_FAILED, true)
      );
    }
  }

  private void finishBind(BindOperation operation) {
    synchronized (operation) {
      if (!isCurrentBind(operation)) {
        return;
      }
      BlockRef bContainer = blockAt(operation.partner());
      if (bContainer.container() == null || !canUseContainer(operation.player(), bContainer)) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.TARGET_LOST, true);
        return;
      }

      operation.partnerSnapshot().set(snapshotLink(bContainer));
      if (!writeLink(bContainer, operation.source(), operation.linkId(), operation.player().uuid())) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.ACTIVATION_FAILED, true);
        return;
      }
      loadBindRegion(
          operation.source(),
          () -> confirmSourceAndFinalize(operation),
          () -> failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
              AbilityRefundReason.ACTIVATION_FAILED, true)
      );
    }
  }

  private void confirmSourceAndFinalize(BindOperation operation) {
    synchronized (operation) {
      if (!isCurrentBind(operation)) {
        return;
      }
      BlockRef source = blockAt(operation.source());
      if (source.container() == null
          || !canUseContainer(operation.player(), source)
          || !linkMatches(source, operation.linkId(), operation.partner())) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.TARGET_LOST, true);
        return;
      }
      if (!AdaptApi.scheduler().runEntity(operation.player(), () -> finalizeBindOwned(operation))) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.ACTIVATION_FAILED, true);
      }
    }
  }

  private void finalizeBindOwned(BindOperation operation) {
    PlayerRef p = operation.player();
    synchronized (operation) {
      if (!canFinalizeBind(isCurrentBind(operation), p.isOnline(), getActiveLevel(p) > 0)) {
        failBindOperation(operation, Text.key("adapt.rift.conduit.msg_stale"),
            AbilityRefundReason.ACTIVATION_ABORTED, true);
        return;
      }
      if (!operation.completed().compareAndSet(false, true)) {
        return;
      }
      pendingBinds.remove(operation.playerId(), operation);
    }
    if (!settleBindReservation(p, operation.reservation())) {
      rollbackEndpoints(operation);
      failBind(p, Text.key("adapt.rift.conduit.msg_stale"));
      return;
    }
    releaseEndpoints(operation.source(), operation.partner());
    remember(p, operation.source(), operation.partner(), operation.linkId());

    addStat(p, "rift.conduit.links-formed", 1);
    xp(p, getConfig().xpOnLink, "rift:conduit:link");
    p.sendMessage(TextFormat.LIGHT_PURPLE + Text.key("adapt.rift.conduit.msg_linked").resolve());
    Loc source = operation.source();
    AdaptApi.scheduler().runAt(operation.partner(), () -> cue(
        operation.partner().add(0.5, 0.5, 0.5),
        new FxCue(RiftCues.CONDUIT, RiftCues.path(operation.partner(), source)),
        FxPriority.TRANSITION,
        FxKind.AESTHETIC,
        p,
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.REVERSE_PORTAL, 4, 0, 0.6, 0, 0.2, 0.03)
              .chord(Sounds.BLOCK_CONDUIT_ACTIVATE, 0.6f, 1.1f,
                  Sounds.BLOCK_BEACON_ACTIVATE, 0.4f, 1.4f);
          RiftCues.ringRig(this, operation.partner().add(0.5, 1.0, 0.5), p, 0.4D, 1.1D);
        }));
  }

  private void failBind(PlayerRef p, Text messageKey) {
    if (!p.isOnline()) {
      return;
    }
    p.sendMessage(TextFormat.RED + messageKey.resolve());
    cue(p.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 3, 0.2)
        .sound(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.6f, 0.6f));
  }

  private void deliverCreatedTaglock(PlayerRef p, ItemRef taglock, boolean defaultConsumed) {
    ItemRef hand = p.inventory().mainHand();
    if (defaultConsumed && (hand == null || hand.type().isAir())) {
      p.inventory().setMainHand(taglock);
      return;
    }
    deliverExactTaglock(p, taglock);
  }

  private BindReservation reserveTaglock(PlayerRef p, String linkId) {
    ItemRef hand = p.inventory().mainHand();
    if (!isConduitTaglock(hand) || !linkId.equals(getTaglockLinkId(hand))) {
      return null;
    }
    ItemRef unit = hand.copyWithAmount(1);
    AtomicReference<ItemRef> defaultItem = new AtomicReference<>();
    AbilityCharge charge = payItemCostDeferred(p, "bind", unit, 1, () -> {
      ItemRef current = p.inventory().mainHand();
      if (!isConduitTaglock(current) || !linkId.equals(getTaglockLinkId(current))) {
        return false;
      }
      ItemRef reserved = current.copyWithAmount(1);
      try {
        decrementItemstack(current, p);
        p.data().set(reservationKey, items().serialize(reserved));
        defaultItem.set(reserved);
        return true;
      } catch (RuntimeException error) {
        deliverExactTaglock(p, reserved);
        p.data().remove(reservationKey);
        AdaptApi.log().error("RiftConduit failed", error);
        return false;
      }
    });
    if (!charge.allowed()) {
      ItemRef consumed = defaultItem.get();
      if (consumed != null) {
        deliverExactTaglock(p, consumed);
        p.data().remove(reservationKey);
      }
      return null;
    }
    return new BindReservation(charge, defaultItem.get(), new AtomicBoolean());
  }

  private boolean settleBindReservation(PlayerRef p, BindReservation reservation) {
    if (!reservation.resolved().compareAndSet(false, true)) {
      return false;
    }
    boolean settled = settleCost(reservation.charge().activationId());
    if (!acceptSettlement(
        reservation.defaultItem() != null,
        reservation.charge().defaultCostSuppressed(),
        settled
    )) {
      AdaptApi.log().warn("Rift Conduit could not settle the deferred provider cost for " + p.uuid() + ".");
      return false;
    }
    if (reservation.defaultItem() != null) {
      p.data().remove(reservationKey);
    }
    return true;
  }

  private void refundBindReservation(PlayerRef p, BindReservation reservation, AbilityRefundReason reason) {
    ItemRef item = releaseProviderReservation(reservation, reason);
    if (item == null) {
      return;
    }
    try {
      deliverExactTaglock(p, item);
      p.data().remove(reservationKey);
    } catch (Throwable error) {
      AdaptApi.log().error("Rift Conduit could not return a reserved taglock to " + p.uuid() + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
    }
  }

  private ItemRef releaseProviderReservation(BindReservation reservation, AbilityRefundReason reason) {
    if (reservation == null || !reservation.resolved().compareAndSet(false, true)) {
      return null;
    }
    boolean refunded = refundCost(reservation.charge().activationId(), reason);
    if (reservation.charge().defaultCostSuppressed() && !refunded) {
      AdaptApi.log().warn("Rift Conduit could not resolve the deferred provider cost for "
          + reservation.charge().activationId() + ".");
    }
    return reservation.defaultItem();
  }

  private void failBindOperation(BindOperation operation, Text messageKey,
                                 AbilityRefundReason reason, boolean feedback) {
    synchronized (operation) {
      if (!operation.completed().compareAndSet(false, true)) {
        return;
      }
      pendingBinds.remove(operation.playerId(), operation);
    }
    rollbackEndpoints(operation);
    Runnable finishFailure = () -> {
      refundBindReservation(operation.player(), operation.reservation(), reason);
      if (feedback) {
        failBind(operation.player(), messageKey);
      }
    };
    if (!AdaptApi.scheduler().runEntity(operation.player(), finishFailure)) {
      releaseProviderReservation(operation.reservation(), reason);
    }
  }

  private boolean isCurrentBind(BindOperation operation) {
    return !operation.completed().get()
        && pendingBinds.get(operation.playerId()) == operation
        && isRuntimeRegistered();
  }

  private boolean reserveEndpoints(Loc source, Loc partner) {
    EndpointKey sourceKey = endpointKey(source);
    EndpointKey partnerKey = endpointKey(partner);
    synchronized (bindingEndpoints) {
      if (bindingEndpoints.contains(sourceKey) || bindingEndpoints.contains(partnerKey)) {
        return false;
      }
      bindingEndpoints.add(sourceKey);
      bindingEndpoints.add(partnerKey);
      return true;
    }
  }

  private void releaseEndpoints(Loc source, Loc partner) {
    synchronized (bindingEndpoints) {
      bindingEndpoints.remove(endpointKey(source));
      bindingEndpoints.remove(endpointKey(partner));
    }
  }

  private EndpointKey endpointKey(Loc location) {
    return new EndpointKey(
        location.world().uid(),
        location.blockX(),
        location.blockY(),
        location.blockZ()
    );
  }

  private EndpointSnapshot snapshotLink(BlockRef container) {
    DataHolder data = container.blockEntityData();
    return new EndpointSnapshot(
        data == null ? null : data.get(partnerKey),
        data == null ? null : data.get(linkKey),
        data == null ? null : data.get(ownerKey)
    );
  }

  private void rollbackEndpoints(BindOperation operation) {
    EndpointSnapshot sourceSnapshot = operation.sourceSnapshot().get();
    EndpointSnapshot partnerSnapshot = operation.partnerSnapshot().get();
    int restoreCount = (sourceSnapshot == null ? 0 : 1) + (partnerSnapshot == null ? 0 : 1);
    if (restoreCount == 0) {
      releaseEndpoints(operation.source(), operation.partner());
      return;
    }
    AtomicInteger remaining = new AtomicInteger(restoreCount);
    Runnable completed = () -> {
      if (remaining.decrementAndGet() == 0) {
        releaseEndpoints(operation.source(), operation.partner());
      }
    };
    if (sourceSnapshot != null) {
      loadBindRegion(
          operation.source(),
          () -> {
            restoreEndpoint(operation.source(), operation.linkId(), sourceSnapshot);
            completed.run();
          },
          () -> {
            reportRollbackFailure(operation.source(), operation.linkId());
            completed.run();
          }
      );
    }
    if (partnerSnapshot != null) {
      loadBindRegion(
          operation.partner(),
          () -> {
            restoreEndpoint(operation.partner(), operation.linkId(), partnerSnapshot);
            completed.run();
          },
          () -> {
            reportRollbackFailure(operation.partner(), operation.linkId());
            completed.run();
          }
      );
    }
  }

  private void restoreEndpoint(Loc location, String operationLinkId, EndpointSnapshot snapshot) {
    BlockRef container = blockAt(location);
    DataHolder data = container.container() == null ? null : container.blockEntityData();
    if (data == null) {
      return;
    }
    if (!shouldRestoreEndpoint(data.get(linkKey), operationLinkId)) {
      return;
    }
    restoreValue(data, partnerKey, snapshot.partner());
    restoreValue(data, linkKey, snapshot.linkId());
    restoreValue(data, ownerKey, snapshot.owner());
  }

  private void restoreValue(DataHolder data, DataKey<String> key, String value) {
    if (value == null) {
      data.remove(key);
    } else {
      data.set(key, value);
    }
  }

  private void reportRollbackFailure(Loc location, String linkId) {
    AdaptApi.log().error("Rift Conduit could not roll back link " + linkId + " at " + location + ".", null);
  }

  private void loadBindRegion(Loc location, Runnable task, Runnable failure) {
    WorldRef world = location.world();
    Runnable guardedTask = () -> {
      try {
        task.run();
      } catch (Throwable error) {
        AdaptApi.log().error("RiftConduit failed", error);
        failure.run();
      }
    };
    if (world.isChunkLoaded(location.chunkX(), location.chunkZ())) {
      if (!AdaptApi.scheduler().runAt(location, guardedTask)) {
        failure.run();
      }
      return;
    }

    CompletableFuture<Void> load;
    try {
      load = world.loadChunkAsync(location.chunkX(), location.chunkZ());
    } catch (Throwable error) {
      AdaptApi.log().error("RiftConduit failed", error);
      failure.run();
      return;
    }
    if (load == null) {
      failure.run();
      return;
    }
    load.whenComplete((Void ignored, Throwable error) -> {
      if (error != null) {
        AdaptApi.log().error("RiftConduit failed", error);
        failure.run();
        return;
      }
      if (!AdaptApi.scheduler().runAt(location, guardedTask)) {
        failure.run();
      }
    });
  }

  @Handle
  public void on(PlayerQuitEvent event) {
    UUID playerId = event.player().uuid();
    BindOperation operation = pendingBinds.get(playerId);
    if (operation != null) {
      failBindOperation(
          operation,
          Text.key("adapt.rift.conduit.msg_stale"),
          AbilityRefundReason.PLAYER_LEFT,
          false
      );
    }
  }

  @Handle
  public void on(PlayerJoinEvent event) {
    restoreReservedTaglock(event.player());
  }

  private void restoreReservedTaglock(PlayerRef p) {
    byte[] serialized = p.data().get(reservationKey);
    if (serialized == null || serialized.length == 0) {
      return;
    }
    try {
      deliverExactTaglock(p, items().deserialize(serialized));
      p.data().remove(reservationKey);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Rift Conduit could not recover a reserved taglock for " + p.uuid() + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
    }
  }

  @Override
  public void unregister() {
    for (BindOperation operation : List.copyOf(pendingBinds.values())) {
      failBindOperation(
          operation,
          Text.key("adapt.rift.conduit.msg_stale"),
          AbilityRefundReason.ADAPTATION_DISABLED,
          false
      );
    }
    pendingBinds.clear();
    super.unregister();
  }

  static boolean acceptSettlement(boolean defaultConsumed, boolean defaultCostSuppressed, boolean settled) {
    return defaultConsumed || !defaultCostSuppressed || settled;
  }

  static boolean canFinalizeBind(boolean current, boolean online, boolean learned) {
    return current && online && learned;
  }

  static boolean shouldRestoreEndpoint(String currentLinkId, String operationLinkId) {
    return operationLinkId != null && operationLinkId.equals(currentLinkId);
  }

  static void deliverExactTaglock(PlayerRef p, ItemRef item) {
    for (ItemRef leftover : p.inventory().addItem(item)) {
      p.world().dropItemNaturally(p.location().position(), leftover);
    }
  }

  /** {@code rewarded} false moves the items without stats or XP. */
  private void flowFromSource(PlayerRef p, Loc sourceLoc, int throughput, double xpPerFlow, UUID closingPlayerId, Items selection,
                              boolean rewarded) {
    BlockRef source = blockAt(sourceLoc);
    InventoryRef sourceInventory = source.container();
    if (sourceInventory == null || !canUseContainer(p, source)) {
      return;
    }

    LinkRef link = readLink(source);
    if (link == null) {
      return;
    }

    DataHolder sourceData = source.blockEntityData();
    String owner = sourceData == null ? null : sourceData.get(ownerKey);
    Items chosen = closingPlayerId.toString().equals(owner) ? selection : Items.ALL;
    List<ItemRef> moving = RiftItemMoves.take(sourceInventory, throughput, (Id type) -> acceptsItem(chosen, type));
    if (moving.isEmpty()) {
      return;
    }

    Loc partnerLoc = link.location();
    String linkId = link.linkId();
    AtomicBoolean settled = new AtomicBoolean(false);
    boolean recoveryScheduled = AdaptApi.scheduler().runAt(sourceLoc, () -> {
      if (settled.compareAndSet(false, true)) {
        restoreToSource(sourceLoc, moving);
      }
    }, FLOW_DELIVERY_TIMEOUT_TICKS);
    if (!recoveryScheduled) {
      settled.set(true);
      RiftItemMoves.drop(sourceLoc, RiftItemMoves.put(sourceInventory, moving));
      return;
    }

    try {
      Chunks.load(partnerLoc, () -> {
        boolean scheduled = AdaptApi.scheduler().runAt(partnerLoc, () -> {
          if (settled.compareAndSet(false, true)) {
            depositToPartner(p, sourceLoc, partnerLoc, linkId, moving, xpPerFlow, rewarded);
          }
        });
        if (!scheduled && settled.compareAndSet(false, true)) {
          restoreToSource(sourceLoc, moving);
        }
      });
    } catch (Throwable error) {
      AdaptApi.log().error("Rift Conduit transfer " + linkId + " could not start partner loading at "
          + partnerLoc + "; returning " + RiftItemMoves.total(moving) + " items to " + sourceLoc + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
      if (settled.compareAndSet(false, true)) {
        RiftItemMoves.drop(sourceLoc, RiftItemMoves.put(sourceInventory, moving));
      }
    }
  }

  private void depositToPartner(PlayerRef p, Loc sourceLoc, Loc partnerLoc, String linkId,
                                List<ItemRef> moving, double xpPerFlow, boolean rewarded) {
    List<ItemRef> leftovers;
    try {
      BlockRef partner = blockAt(partnerLoc);
      InventoryRef partnerInventory = partner.container();
      if (partnerInventory == null
          || !linkMatches(partner, linkId, sourceLoc)
          || !canUseContainer(p, partner)) {
        restoreToSource(sourceLoc, moving);
        return;
      }
      leftovers = RiftItemMoves.put(partnerInventory, moving);
    } catch (Throwable error) {
      AdaptApi.log().error("Rift Conduit transfer " + linkId + " failed while depositing at " + partnerLoc
          + "; returning " + RiftItemMoves.total(moving) + " items to " + sourceLoc + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
      restoreToSource(sourceLoc, moving);
      return;
    }
    if (!leftovers.isEmpty()) {
      restoreToSource(sourceLoc, leftovers);
    }
    flowed(p, sourceLoc, partnerLoc, moving, leftovers, xpPerFlow, rewarded);
  }

  /** Effects, stats and XP for a deposit that already landed; a failure here must not hand the items back again. */
  private void flowed(PlayerRef p, Loc sourceLoc, Loc partnerLoc, List<ItemRef> moving, List<ItemRef> leftovers,
                      double xpPerFlow, boolean rewarded) {
    int moved = RiftItemMoves.total(moving) - RiftItemMoves.total(leftovers);
    if (moved <= 0) {
      return;
    }

    streamFx(p, sourceLoc, partnerLoc, moving, leftovers);
    cue(partnerLoc.add(0.5, 0.9, 0.5), new FxCue(RiftCues.CONDUIT, RiftCues.facing(p.eyeLocation().direction())),
        FxPriority.AMBIENT, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 6, 0, 0.3, 0, 0.2, 0.03)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4f, 1.6f));
    if (!rewarded) {
      return;
    }
    int delivered = moved;
    Map<Id, Integer> deliveredByType = deliveredByType(moving, leftovers);
    Map<Id, Integer> stackSizes = stackSizes(moving);
    AdaptApi.scheduler().runEntity(p, () -> {
      if (!p.isOnline()) {
        return;
      }
      addStat(p, "rift.conduit.items-flowed", delivered);
      double credited = 0D;
      for (Map.Entry<Id, Integer> entry : deliveredByType.entrySet()) {
        credited += ItemTransferXp.claim(getSkill(), p, entry.getKey().legacyName(), entry.getValue(),
            stackSizes.get(entry.getKey()), getConfig().transferXpWindowMillis);
      }
      if (credited > 0D) {
        xp(p, credited * xpPerFlow, "rift:conduit:flow");
      }
    });
  }

  private static Map<Id, Integer> deliveredByType(List<ItemRef> moving, List<ItemRef> leftovers) {
    Map<Id, Integer> delivered = new HashMap<>();
    for (ItemRef stack : moving) {
      delivered.merge(stack.type(), stack.amount(), Integer::sum);
    }
    for (ItemRef stack : leftovers) {
      delivered.merge(stack.type(), -stack.amount(), Integer::sum);
    }
    delivered.values().removeIf((Integer amount) -> amount <= 0);
    return delivered;
  }

  private static Map<Id, Integer> stackSizes(List<ItemRef> moving) {
    Map<Id, Integer> sizes = new HashMap<>();
    for (ItemRef stack : moving) {
      sizes.putIfAbsent(stack.type(), Math.max(1, stack.maxStackSize()));
    }
    return sizes;
  }

  /**
   * The moved stacks stream out of the source into a small tear and fall out of a tear over the partner, and a faint
   * thread links the two containers for the player while they are in the same world.
   */
  private void streamFx(PlayerRef p, Loc sourceLoc, Loc partnerLoc, List<ItemRef> moving, List<ItemRef> leftovers) {
    if (!RiftFidelity.flies()) {
      return;
    }
    Loc sourceTop = sourceLoc.add(0.5D, 1.2D, 0.5D);
    Loc partnerTop = partnerLoc.add(0.5D, 1.4D, 0.5D);
    int shown = 0;
    for (ItemRef item : moving) {
      if (shown++ >= 6) {
        break;
      }
      RiftFidelity.intoTear(this, item, sourceLoc.add(0.5D, 0.6D, 0.5D), sourceTop, p);
      RiftFidelity.intoTear(this, item, partnerTop, partnerLoc.add(0.5D, 0.6D, 0.5D), p);
    }
    if (sourceLoc.sameWorld(partnerLoc) && sourceLoc.distanceSquared(partnerLoc) <= 96D * 96D) {
      RiftFidelity.tether(p, "conduit-" + p.uuid(), sourceTop, partnerTop, 40);
    }
  }

  /**
   * Where links can be drawn, a player looking at one of their own linked containers sees a faint thread to its
   * partner for as long as they keep looking.
   */
  @Override
  public void onTick() {
    if (!RiftFidelity.flies()) {
      return;
    }
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      if (getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> showLookedAtLink(player));
      }
    }
  }

  private void showLookedAtLink(PlayerRef player) {
    BlockRef looked = player.isOnline() ? player.targetBlock(LOOK_RANGE) : null;
    if (looked == null || !isConduitContainer(looked)) {
      return;
    }
    DataHolder data = looked.blockEntityData();
    LinkRef link = data == null || !player.uuid().toString().equals(data.get(ownerKey)) ? null : readLink(looked);
    if (link == null || !link.location().sameWorld(looked.location())
        || link.location().distanceSquared(looked.location()) > 96D * 96D) {
      return;
    }
    RiftFidelity.tether(player, "conduit-look-" + player.uuid(), looked.location().add(0.5D, 1.1D, 0.5D),
        link.location().add(0.5D, 1.1D, 0.5D), LOOK_THREAD_TICKS);
  }

  private void restoreToSource(Loc sourceLoc, List<ItemRef> items) {
    if (items.isEmpty()) {
      return;
    }
    loadBindRegion(
        sourceLoc,
        () -> {
          InventoryRef container = blockAt(sourceLoc).container();
          if (container != null) {
            RiftItemMoves.drop(sourceLoc, RiftItemMoves.put(container, items));
          } else {
            RiftItemMoves.drop(sourceLoc, items);
          }
        },
        () -> AdaptApi.log().error("Rift Conduit stranded " + RiftItemMoves.total(items)
            + " items because their source transfer recovery could not run at " + sourceLoc + ".", null)
    );
  }

  private boolean isConduitContainer(BlockRef block) {
    return ItemKinds.isStorage(block.state()) && block.container() != null;
  }

  private boolean canAccessContainer(PlayerRef player, BlockRef block) {
    if (block.container() == null) {
      return false;
    }
    List<BlockRef> physicalBlocks = ProtectionProbes.containerBlocks(block, false);
    if (AdaptApi.scheduler().isRegionized()) {
      for (BlockRef physicalBlock : physicalBlocks) {
        if (!AdaptApi.scheduler().owns(physicalBlock.location())) {
          return false;
        }
      }
    }
    List<BlockRef> blocks = ProtectionProbes.containerBlocks(block, true);
    for (BlockRef physicalBlock : blocks) {
      if (!canAccessChest(player, physicalBlock.location())) {
        return false;
      }
    }
    try {
      for (BlockRef physicalBlock : blocks) {
        if (!physicalBlock.equals(block) && !ProtectionProbes.attemptBlockUse(player, physicalBlock)) {
          return false;
        }
      }
      return true;
    } catch (RuntimeException error) {
      AdaptApi.log().error("Rift Conduit could not verify container access for " + player.uuid() + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
      return false;
    }
  }

  private boolean canUseContainer(PlayerRef player, BlockRef containerBlock) {
    if (!AdaptApi.scheduler().owns(player) || !player.isOnline()) {
      return false;
    }

    List<BlockRef> blocks = ProtectionProbes.containerBlocks(containerBlock, false);
    for (BlockRef block : blocks) {
      if (!AdaptApi.scheduler().owns(block.location())
          || !canAccessChest(player, block.location())) {
        return false;
      }
    }

    try {
      return ProtectionProbes.attemptContainerOpen(player, blocks);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Rift Conduit could not verify container access for " + player.uuid() + ".", null);
      AdaptApi.log().error("RiftConduit failed", error);
      return false;
    }
  }

  public LinkRef readLink(BlockRef container) {
    DataHolder data = container.blockEntityData();
    if (data == null) {
      return null;
    }
    String partnerRaw = data.get(partnerKey);
    String linkId = data.get(linkKey);
    if (partnerRaw == null || linkId == null) {
      return null;
    }
    ConduitLocation decoded = decodeLocation(partnerRaw);
    if (decoded == null) {
      return null;
    }
    WorldRef world = resolveWorld(decoded.worldKey());
    if (world == null) {
      return null;
    }
    return new LinkRef(new Loc(world, decoded.x(), decoded.y(), decoded.z()), linkId);
  }

  /**
   * Both containers of every link the owner formed, each with its own location, newest last; empty when the owner is
   * offline. Read from the owner's saved list, not the blocks, so an entry can name a container that has since been
   * broken or relinked: check the block before using it.
   */
  public List<LinkRef> links(UUID owner) {
    PlayerRef player = AdaptApi.platform().host().player(owner);
    List<LinkRef> links = new ArrayList<>();
    List<String> saved = player == null || !player.isOnline() ? null : player.data().get(boundKey);
    if (saved == null) {
      return links;
    }
    for (String entry : saved) {
      int split = entry.indexOf('#');
      ConduitLocation decoded = split <= 0 ? null : decodeLocation(entry.substring(split + 1));
      WorldRef world = decoded == null ? null : resolveWorld(decoded.worldKey());
      if (world != null) {
        links.add(new LinkRef(new Loc(world, decoded.x(), decoded.y(), decoded.z()), entry.substring(0, split)));
      }
    }
    return links;
  }

  private void remember(PlayerRef p, Loc source, Loc partner, String linkId) {
    List<String> saved = p.data().get(boundKey);
    List<String> entries = new ArrayList<>(saved == null ? List.of() : saved);
    for (Loc end : List.of(source, partner)) {
      String place = encodeLocation(end.world().key().toString(), end.blockX(), end.blockY(), end.blockZ());
      entries.removeIf((String entry) -> entry.endsWith("#" + place));
      entries.add(linkId + "#" + place);
    }
    while (entries.size() > MAX_REMEMBERED_ENDPOINTS) {
      entries.remove(0);
    }
    p.data().set(boundKey, entries);
  }

  private boolean writeLink(BlockRef container, Loc partner, String linkId, UUID owner) {
    DataHolder data = container.blockEntityData();
    if (data == null) {
      return false;
    }
    data.set(partnerKey,
        encodeLocation(partner.world().key().toString(), partner.blockX(), partner.blockY(), partner.blockZ()));
    data.set(linkKey, linkId);
    data.set(ownerKey, owner.toString());
    return true;
  }

  private boolean linkMatches(BlockRef partner, String linkId, Loc sourceLoc) {
    DataHolder data = partner.blockEntityData();
    if (data == null) {
      return false;
    }
    String partnerLinkId = data.get(linkKey);
    if (partnerLinkId == null || !partnerLinkId.equals(linkId)) {
      return false;
    }
    ConduitLocation decoded = decodeLocation(data.get(partnerKey));
    return decoded != null
        && decoded.worldKey().equals(sourceLoc.world().key().toString())
        && decoded.x() == sourceLoc.blockX()
        && decoded.y() == sourceLoc.blockY()
        && decoded.z() == sourceLoc.blockZ();
  }

  ItemRef makeTaglock(Loc loc, String linkId) {
    boolean registered = RiftFidelity.registered();
    ItemRef item = registered ? RiftDeclarations.CONDUIT_TAGLOCK.create(1) : items().create(ENDER_PEARL, 1);
    item.setDisplayName(TextFormat.LIGHT_PURPLE + Text.key("adapt.rift.conduit.taglock_name").resolve());
    List<String> lore = new ArrayList<>();
    lore.add(TextFormat.GRAY + Text.key("adapt.rift.conduit.taglock_lore1").resolve());
    lore.add(TextFormat.DARK_GRAY.toString() + loc.blockX() + ", " + loc.blockY() + ", " + loc.blockZ());
    lore.add(TextFormat.DARK_GRAY + Text.key("adapt.rift.conduit.taglock_lore2").resolve());
    item.setLore(lore);
    item.data().set(taglockLocKey,
        encodeLocation(loc.world().key().toString(), loc.blockX(), loc.blockY(), loc.blockZ()));
    item.data().set(taglockIdKey, linkId);
    if (!registered) {
      ItemArt.applyLook(item, "rift-conduit-taglock");
    }
    return item;
  }

  private boolean isConduitTaglock(ItemRef stack) {
    if (!RegisteredItems.baseOrRegistered(stack, RiftDeclarations.CONDUIT_TAGLOCK)) {
      return false;
    }
    DataHolder data = stack.data();
    return data.has(taglockLocKey) && data.has(taglockIdKey);
  }

  private String getTaglockLocation(ItemRef stack) {
    if (!isConduitTaglock(stack)) {
      return null;
    }
    return stack.data().get(taglockLocKey);
  }

  private String getTaglockLinkId(ItemRef stack) {
    if (!isConduitTaglock(stack)) {
      return null;
    }
    return stack.data().get(taglockIdKey);
  }

  private boolean sameBlock(Loc a, Loc b) {
    return a.sameWorld(b)
        && a.blockX() == b.blockX()
        && a.blockY() == b.blockY()
        && a.blockZ() == b.blockZ();
  }

  private static BlockRef blockAt(Loc location) {
    return location.world().blockAt(location);
  }

  private static @Nullable UUID parseUuid(String value) {
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  private static Loc blockLocation(Loc location) {
    return new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ());
  }

  @Override
  protected void normalizeLoadedConfig(Config config) {
    config.transferXpWindowMillis = Math.max(1000L, Math.min(86400000L, config.transferXpWindowMillis));
  }

  private static WorldRef resolveWorld(String worldKey) {
    Id id = Id.tryParse(worldKey);
    return id == null ? null : AdaptApi.platform().host().world(id);
  }

  private boolean isCrossDimension(int level) {
    return getConfig().crossDimensionAtMax && level >= getMaxLevel();
  }

  private int getThroughput(int level) {
    return boundedThroughput(getConfig().throughputBase + (getLevelPercent(level) * getConfig().throughputFactor));
  }

  private double getRange(int level) {
    return boundedRange(getConfig().rangeBase + (getLevelPercent(level) * getConfig().rangeFactor));
  }

  static int boundedThroughput(double value) {
    if (!Double.isFinite(value)) {
      return 1;
    }
    return Math.max(1, Math.min(HARD_MAX_FLOW_ITEMS, (int) Math.round(value)));
  }

  static double boundedRange(double value) {
    if (!Double.isFinite(value)) {
      return 1D;
    }
    return Math.max(1D, Math.min(HARD_MAX_RANGE, value));
  }

  static String encodeLocation(String worldKey, int x, int y, int z) {
    return parseWorldKey(worldKey) + "|" + x + "|" + y + "|" + z;
  }

  static ConduitLocation decodeLocation(String raw) {
    if (raw == null) {
      return null;
    }
    int p3 = raw.lastIndexOf('|');
    if (p3 <= 0) {
      return null;
    }
    int p2 = raw.lastIndexOf('|', p3 - 1);
    if (p2 <= 0) {
      return null;
    }
    int p1 = raw.lastIndexOf('|', p2 - 1);
    if (p1 <= 0) {
      return null;
    }
    try {
      String worldKey = parseWorldKey(raw.substring(0, p1));
      int x = Integer.parseInt(raw.substring(p1 + 1, p2));
      int y = Integer.parseInt(raw.substring(p2 + 1, p3));
      int z = Integer.parseInt(raw.substring(p3 + 1));
      return new ConduitLocation(worldKey, x, y, z);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  /** A fully qualified world key such as {@code minecraft:overworld}; anything else is rejected. */
  private static String parseWorldKey(String serialized) {
    String value = serialized.trim();
    int separator = value.indexOf(':');
    if (separator <= 0 || separator == value.length() - 1) {
      throw new IllegalArgumentException("World identity must be a fully qualified namespaced key: " + value);
    }
    String namespace = value.substring(0, separator);
    String path = value.substring(separator + 1);
    if (!WORLD_NAMESPACE.matcher(namespace).matches() || !WORLD_PATH.matcher(path).matches()) {
      throw new IllegalArgumentException("Invalid world identity: " + value);
    }
    return namespace + ":" + path;
  }

  @ConfigDescription("Bind two containers with paired taglocks; items placed in one flow to the other, and cross dimensions at max level.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base number of items moved per flow before level scaling.", impact = "Higher values move more items each time a linked container is closed, up to a hard 1152-item limit.")
    double throughputBase = 48;
    @ConfigDoc(value = "Additional items moved per flow granted at max level, scaling with level.", impact = "Higher values widen the gap between low-level and max-level throughput.")
    double throughputFactor = 336;
    @ConfigDoc(value = "Base binding range in blocks before level scaling.", impact = "Higher values allow linking containers that are further apart, up to a hard 512-block limit.")
    double rangeBase = 24;
    @ConfigDoc(value = "Additional binding range in blocks granted at max level, scaling with level.", impact = "Higher values let higher levels link containers much further apart.")
    double rangeFactor = 200;
    @ConfigDoc(value = "Allows binding across different worlds once the adaptation reaches max level.", impact = "True lets a max-level link ignore world and distance limits; false keeps every link same-world.")
    boolean crossDimensionAtMax = true;
    @ConfigDoc(value = "Skill XP granted when a new link is formed.", impact = "Higher values grant more skill XP per link created.")
    double xpOnLink = 30;
    @ConfigDoc(value = "Skill XP granted per item flowed between linked containers.", impact = "Higher values grant more skill XP as items move through the conduit.")
    double xpPerFlow = 0.4;
    @ConfigDoc(value = "Milliseconds to replenish one stack of flow XP credit per material.", impact = "Higher values reduce rewards for moving the same material back and forth.")
    long transferXpWindowMillis = 600000L;
    @ConfigDoc(value = "Ticks after a hopper feeds a linked container before it flows to its partner, for an owner who masterworked Rift.", impact = "Higher values gather more hopper input into each flow and run flows less often.")
    int masterworkHopperFlowDelayTicks = 20;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 3;
    }
  }

  enum ConduitGesture {
    IGNORE,
    CANCEL_ONLY,
    NEED_CONTAINER,
    BIND,
    CAPTURE
  }

  record ConduitLocation(String worldKey, int x, int y, int z) {
  }

  public record LinkRef(Loc location, String linkId) {
  }

  record EndpointSnapshot(String partner, String linkId, String owner) {
  }

  private record EndpointKey(UUID worldId, int x, int y, int z) {
  }

  private record BindReservation(
      AbilityCharge charge,
      ItemRef defaultItem,
      AtomicBoolean resolved
  ) {
  }

  private record BindOperation(
      PlayerRef player,
      UUID playerId,
      Loc source,
      Loc partner,
      String linkId,
      BindReservation reservation,
      AtomicReference<EndpointSnapshot> sourceSnapshot,
      AtomicReference<EndpointSnapshot> partnerSnapshot,
      AtomicBoolean completed
  ) {
  }

  public enum Items { ALL, BLOCKS, FOOD }
}
