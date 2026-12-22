package art.arcane.adapt.content.adaptation.rift.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.Chunks;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.rift.RiftAnchors;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftDoorway;
import art.arcane.adapt.content.adaptation.rift.RiftEnderchest;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.adaptation.rift.RiftMagnet;
import art.arcane.adapt.content.adaptation.rift.RiftPearls;
import art.arcane.adapt.content.adaptation.rift.RiftPocket;
import art.arcane.adapt.content.adaptation.rift.RiftRemoteContainers;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/**
 * Inflated Pocket Dimension, Void Magnet and Easy Enderchest fused, with the anchor network that replaces Rift Gate,
 * Remote Access and Rift Conduit: sneak-punching the air with an empty hand opens your ender chest anywhere, nearby
 * drops are pulled into it, placed blocks are refilled from it, and Rift Anchors carry you, open their containers and
 * send items between them.
 */
public class PocketRealm extends SkillUpgrade<PocketRealm.Config> {
  public static final Id ID = Id.adapt("rift/upgrade/pocket_realm");

  private static final Id LODESTONE = Id.minecraft("lodestone");
  private Subscription magnetKey = Subscription.NONE;
  private Subscription openKey = Subscription.NONE;
  private static final Id WAYSTONE_CHANNEL = Id.adapt("rift/waystones");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final double ANCHOR_REACH = 8D;
  private static final int WAYSTONE_SEARCH = 16;
  private static final List<Predicate<PlayerRef>> WAYSTONE_KEEPERS = new CopyOnWriteArrayList<>();
  private static final Set<Consumer<RiftAnchors.Anchor>> ANCHOR_LOST = ConcurrentHashMap.newKeySet();
  private static final List<Predicate<PlayerRef>> EMPTY_LEFT_CLICKS = new CopyOnWriteArrayList<>();
  private static final Map<Id, WaystoneRules> WAYSTONE_RULES = new ConcurrentHashMap<>();
  private static final List<BlockFace> SIDES = List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.WEST, BlockFace.EAST);

  private final Cooldowns openCooldowns = cooldowns();
  private final RiftPocket pocket = new RiftPocket(this, (PlayerRef player, Id type) -> true);
  private final RiftMagnet magnet = new RiftMagnet(this, new RiftMagnet.Settings() {
    @Override
    public boolean armed(PlayerRef player) {
      return PocketRealm.this.armed(player);
    }

    @Override
    public int level(PlayerRef player) {
      return getActiveLevel(player, PocketRealm.this::armed);
    }

    @Override
    public double radius(PlayerRef player, int level) {
      return getPullRadius(level);
    }

    @Override
    public int maxItems(int level) {
      return getPullItems(level);
    }

    @Override
    public int pulseTicks(int level) {
      return Math.max(2, getConfig().pullPulseTicks);
    }

    @Override
    public boolean accepts(PlayerRef player, Id type) {
      return true;
    }

    @Override
    public RiftVoidMagnet.Destination destination(PlayerRef player) {
      return RiftVoidMagnet.Destination.CHEST_FIRST;
    }

    @Override
    public void pulled(PlayerRef player, int moved) {
      addStat(player, "rift.pocket-realm.items-pulled", moved);
      cue(player, MutationCue.WORK);
    }
  });
  private final RiftAnchor anchorTool;
  private final RiftRemoteContainers remote = new RiftRemoteContainers(this,
      (PlayerRef player) -> {
        addStat(player, "rift.pocket-realm.remote-opens", 1);
        cue(player, MutationCue.WORK);
      },
      this::fizzle);
  private final Map<UUID, Trip> trips = new ConcurrentHashMap<>();
  private final Set<UUID> doorwayTrips = ConcurrentHashMap.newKeySet();
  private final Map<UUID, RiftVoidMagnet.Control> controls = playerState();
  private RiftAnchors anchors;

  public PocketRealm() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ender_chest"));
    setInterval(50L);
    anchorTool = registerTool(new RiftAnchor(this));
    registerTool(new RiftEye(this));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, RiftVoidMagnet.CONTROL);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getPullRadius(level), 0), 1);
    statLore(v, getPullItems(level), 2);
    statLore(v, getConfig().refillAmount, 3);
    statLore(v, getAnchors(level), 4);
    statLore(v, Format.duration(getChannelTicks(level) * 50D, 1), 5);
    statLore(v, TextFormat.YELLOW, "* ", getConfig().pearlsPerTrip, 6);
    statLore(v, TextFormat.YELLOW, "* ", getConfig().stacksPerPearl, 7);
    if (level >= getConfig().crossDimensionLevel) {
      unlockLore(v, Text.key("adapt.upgrade.rift.pocket_realm.lore8"));
    }
  }

  @Override
  public boolean hasTickDemand() {
    return magnet.hasDemand();
  }

  @Override
  public void onTick() {
    magnet.tick();
  }

  @Override
  public void unregister() {
    magnetKey.cancel();
    openKey.cancel();
    magnet.clear();
    trips.clear();
    doorwayTrips.clear();
    remote.shutdown();
    super.unregister();
  }

  @Override
  protected void onRuntimeActivated() {
    magnetKey = BindingRoute.hold(this, RiftDeclarations.MAGNET, this::engage, this::release);
    openKey = BindingRoute.on(this, RiftDeclarations.POCKET_REALM, this::openPocket);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, RiftDeclarations.MAGNET)) {
      return;
    }
    if (e.isSneaking()) {
      engage(p);
    } else {
      release(p);
    }
  }

  private void engage(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level > 0) {
      magnet.start(p, level);
    }
  }

  private void release(PlayerRef p) {
    if (control(p) == RiftVoidMagnet.Control.SNEAK) {
      magnet.stop(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (control(p) == RiftVoidMagnet.Control.ARMED) {
      int level = getActiveLevel(p);
      if (level > 0) {
        magnet.start(p, level);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    controls.remove(id);
    magnet.stop(id);
    Trip trip = trips.remove(id);
    if (trip != null) {
      trip.fx().cancel();
    }
    doorwayTrips.remove(id);
    remote.playerLeft(id);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    controls.remove(player.player().uuid());
  }

  private RiftVoidMagnet.Control control(PlayerRef p) {
    return controls.computeIfAbsent(p.uuid(), (UUID ignored) -> preference(p, RiftVoidMagnet.CONTROL));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef p = e.player();
    int broken = store().takeLost(p.uuid());
    if (broken > 0) {
      p.sendMessage(TextFormat.RED + Text.key("adapt.tool.rift.anchor.broken").withMarkup("count", String.valueOf(broken)).resolve());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK) {
      openFromBlock(e, p);
      return;
    }
    if (e.action() == InteractAction.LEFT_CLICK_AIR && p.isSneaking() && p.inventory().mainHand().type().isAir()
        && BindingRoute.vanilla(p, RiftDeclarations.POCKET_REALM)) {
      openPocket(p);
    }
  }

  /** A handler for the empty-hand sneak punch at the air; one that answers true uses it up before Pocket Realm opens. */
  public static void onEmptyLeftClick(Predicate<PlayerRef> handler) {
    EMPTY_LEFT_CLICKS.add(handler);
  }

  /** Told when a Rift Anchor block is broken or its record is forgotten; waystones are not anchor blocks. */
  public static Subscription onAnchorLost(Consumer<RiftAnchors.Anchor> listener) {
    ANCHOR_LOST.add(listener);
    return () -> ANCHOR_LOST.remove(listener);
  }

  /**
   * Waystone rules for the players {@code cap} gives a positive cap: waystones count against that cap instead of the
   * anchor cap, a trip to one channels for {@code channelMillis}, and {@code crossDimension} decides whether it may
   * cross worlds. The trip still costs its pearls and lands through the usual checks.
   */
  public static void waystoneRules(Id owner, ToIntFunction<PlayerRef> cap, ToLongFunction<PlayerRef> channelMillis,
                                   Predicate<PlayerRef> crossDimension) {
    WAYSTONE_RULES.put(owner, new WaystoneRules(cap, channelMillis, crossDimension));
  }

  private static @Nullable WaystoneRules waystoneRules(PlayerRef p) {
    for (WaystoneRules rules : WAYSTONE_RULES.values()) {
      if (rules.cap().applyAsInt(p) > 0) {
        return rules;
      }
    }
    return null;
  }

  private record WaystoneRules(ToIntFunction<PlayerRef> cap, ToLongFunction<PlayerRef> channelMillis,
                               Predicate<PlayerRef> crossDimension) {
  }

  private static void anchorLost(RiftAnchors.Anchor anchor) {
    for (Consumer<RiftAnchors.Anchor> listener : ANCHOR_LOST) {
      listener.accept(anchor);
    }
  }

  /** The owner's anchor to return to: their first anchor block, else their first waystone; null without one. */
  public @Nullable RiftAnchors.Anchor primaryAnchor(UUID owner) {
    RiftAnchors.Anchor waystone = null;
    for (RiftAnchors.Anchor anchor : store().of(owner)) {
      if (!anchor.blockless()) {
        return anchor;
      }
      if (waystone == null) {
        waystone = anchor;
      }
    }
    return waystone;
  }

  private int waystoneCount(PlayerRef p) {
    int count = 0;
    for (RiftAnchors.Anchor anchor : store().of(p.uuid())) {
      if (anchor.blockless()) {
        count++;
      }
    }
    return count;
  }

  /** The store's shared cap for a new anchor block: waystones under their own rules are added so they never count. */
  private int blockLimit(PlayerRef p, int anchors) {
    return waystoneRules(p) == null ? anchors : anchors + waystoneCount(p);
  }

  private void openPocket(PlayerRef p) {
    for (Predicate<PlayerRef> handler : EMPTY_LEFT_CLICKS) {
      if (handler.test(p)) {
        return;
      }
    }
    if (!hasActiveAdaptation(p) || !openCooldowns.isReady(p.uuid(), getConfig().openCooldownMillis)) {
      return;
    }
    openCooldowns.mark(p.uuid(), getConfig().openCooldownMillis);
    RiftEnderchest.open(this, p);
    addStat(p, "rift.pocket-realm.opens", 1);
    cue(p, MutationCue.WORK);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPlaceEvent e) {
    store().forget(e.block());
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      return;
    }

    pocket.refillAfterPlace(p, e.block(), getConfig().refillAmount, (PlayerRef player) -> true,
        (PlayerRef player, int moved) -> {
          addStat(player, "rift.pocket-realm.items-refilled", moved);
          cue(player, MutationCue.WORK);
        });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }
    Trip trip = trips.remove(p.uuid());
    if (trip != null) {
      trip.fx().cancel();
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.channel_broken"));
      fizzle(p);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    remote.blockChanged(block);
    RiftAnchors.Anchor anchor = anchorAt(block);
    if (anchor == null || !store().remove(anchor)) {
      return;
    }
    e.setDropItems(false);
    e.setExperience(0);
    UUID owner = anchor.owner();
    if (owner.equals(e.player().uuid())) {
      block.world().dropItemNaturally(block.center().position(), anchorTool.create(CustomItem.Plain.INSTANCE));
      return;
    }
    PlayerRef online = AdaptApi.platform().host().player(owner);
    if (online != null && online.isOnline()) {
      AdaptApi.scheduler().runEntity(online, () -> online.sendMessage(TextFormat.RED
          + Text.key("adapt.tool.rift.anchor.broken").withMarkup("count", String.valueOf(1)).resolve()));
    } else {
      store().markLost(owner);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    e.blocks().removeIf((BlockRef block) -> anchorAt(block) != null);
    for (BlockRef block : e.blocks()) {
      remote.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    e.blocks().removeIf((BlockRef block) -> anchorAt(block) != null);
    for (BlockRef block : e.blocks()) {
      remote.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent e) {
    if (anchorAt(e.block()) != null) {
      e.setCancelled(true);
      return;
    }
    remote.blockChanged(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    remote.blockChanged(e.block());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (anchorAt(block) != null) {
        e.setCancelled(true);
        return;
      }
    }
    for (BlockRef block : e.blocks()) {
      remote.blockChanged(block);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    remote.viewClosed(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      remote.chunkUnloaded(e.world(), e.chunk().x(), e.chunk().z());
    }
  }

  /** Places a Rift Anchor at {@code target}, paid with one {@code item} from the player's hand. */
  void placeAnchor(PlayerRef p, BlockRef target, ItemRef item, int level) {
    int max = getAnchors(level);
    pruneVanished(p);
    if (store().of(p.uuid()).size() >= blockLimit(p, max)) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.full"), "max", max);
      return;
    }
    BuildBatch batch = BuildBatch.of(this, p)
        .limit(1)
        .place(target, AdaptApi.platform().host().items().blockState(LODESTONE), item)
        .onDone((BuildResult result) -> placed(p, target, max, result))
        .build();
    BuildBatches.start(batch);
  }

  private void placed(PlayerRef p, BlockRef target, int max, BuildResult result) {
    if (result.placed() <= 0) {
      fizzle(p);
      return;
    }
    if (RiftFidelity.registered()) {
      RiftDeclarations.RIFT_ANCHOR.place(target, 0);
    }
    if (store().add(p.uuid(), target, blockLimit(p, max)) == null) {
      target.setType(Id.minecraft("air"), false);
      for (ItemRef leftover : p.inventory().addItem(anchorTool.create(CustomItem.Plain.INSTANCE))) {
        p.world().dropItemNaturally(p.location().position(), leftover);
      }
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.full"), "max", max);
      return;
    }
    UseDebounce.bound(p, UseDebounce.Target.of(target));
    int count = store().of(p.uuid()).size();
    HudStatus.show(p, TextFormat.AQUA + Text.key("adapt.tool.rift.anchor.placed").withMarkup("count", String.valueOf(count)).withMarkup("max", String.valueOf(max)).resolve());
    addStat(p, "rift.pocket-realm.anchors-placed", 1);
    cue(p, MutationCue.WORK);
  }

  /** A Rift Eye was used; on one of the player's anchors it opens that anchor's menu, anywhere else travel only. */
  void openFromEye(PlayerRef p, @Nullable BlockRef clicked, int level) {
    pruneVanished(p);
    RiftAnchors.Anchor here = clicked == null ? null : ownAnchor(p, clicked);
    RiftAnchorMenu.open(this, p, here, store().of(p.uuid()), level);
  }

  /** Forgets the player's anchors in loaded chunks that are no longer anchor blocks, however they went. */
  private void pruneVanished(PlayerRef p) {
    for (RiftAnchors.Anchor anchor : store().of(p.uuid())) {
      WorldRef world = anchor.blockless() ? null : anchor.world();
      if (world != null && world.isChunkLoaded(anchor.x() >> 4, anchor.z() >> 4)
          && AdaptApi.scheduler().owns(world, anchor.x() >> 4, anchor.z() >> 4)) {
        store().at(world.blockAt(anchor.x(), anchor.y(), anchor.z()));
      }
    }
  }

  private void openFromBlock(PlayerInteractEvent e, PlayerRef p) {
    BlockRef block = e.clickedBlock();
    if (block == null || !RiftAnchors.isAnchorBlock(block) || p.isSneaking()
        || Mutations.isTool(p.inventory().mainHand())) {
      return;
    }
    RiftAnchors.Anchor here = ownAnchor(p, block);
    int level = getActiveLevel(p);
    if (here == null || level <= 0) {
      return;
    }
    e.setCancelled(true);
    if (!UseDebounce.mayUse(e)) {
      return;
    }
    pruneVanished(p);
    RiftAnchorMenu.open(this, p, here, store().of(p.uuid()), level);
  }

  private @Nullable RiftAnchors.Anchor anchorAt(BlockRef block) {
    return RiftAnchors.isAnchorBlock(block) ? store().at(block) : null;
  }

  /** The player's own anchor at {@code block}, or null. */
  public @Nullable RiftAnchors.Anchor ownAnchor(PlayerRef p, BlockRef block) {
    RiftAnchors.Anchor anchor = store().at(block);
    return anchor != null && anchor.owner().equals(p.uuid()) ? anchor : null;
  }

  /** The player's anchors and waystones, in the order they were made. */
  public List<RiftAnchors.Anchor> anchors(PlayerRef p) {
    return store().of(p.uuid());
  }

  /** How many anchors and waystones the player may have together; 0 without Pocket Realm. */
  public int anchorCap(PlayerRef p) {
    int level = getActiveLevel(p);
    return level <= 0 ? 0 : getAnchors(level);
  }

  /**
   * Sets a waystone for {@code waystone} at {@code feet}, counted against the anchor cap; null when Pocket Realm is not
   * active, the cap is reached or the player already has that waystone.
   */
  public @Nullable RiftAnchors.Anchor addWaystone(PlayerRef p, Loc feet, String waystone, String name) {
    WaystoneRules rules = waystoneRules(p);
    int max = rules == null ? anchorCap(p) : rules.cap().applyAsInt(p);
    int limit = rules == null ? max : max + store().of(p.uuid()).size() - waystoneCount(p);
    RiftAnchors.Anchor added = max <= 0 || feet.world() == null ? null : store().addWaystone(p.uuid(),
        feet.world().uid(), new BlockPos(feet.blockX(), feet.blockY(), feet.blockZ()), waystone, name, limit);
    if (added == null) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.full"), "max", max);
      fizzle(p);
      return null;
    }
    if (AnchorPort.current().available()) {
      AnchorPort.current().place(feet.add(0.5D, 1.6D, 0.5D), new AnchorSpec(WAYSTONE_CHANNEL,
          waystoneKey(p.uuid(), waystone), new FxCue(RiftCues.WAYSTONE, FxArgs.builder().entity("owner", p.uuid())
          .build()), 0, true));
    }
    int count = rules == null ? store().of(p.uuid()).size() : waystoneCount(p);
    HudStatus.show(p, TextFormat.AQUA + Text.key("adapt.tool.rift.anchor.waystone_set").withMarkup("count", String.valueOf(count)).withMarkup("max", String.valueOf(max)).resolve());
    cue(p, MutationCue.WORK);
    return added;
  }

  /** The player's waystone for {@code waystone}, or null. */
  public @Nullable RiftAnchors.Anchor waystone(PlayerRef p, String waystone) {
    return store().waystoneOf(p.uuid(), waystone);
  }

  /** Removes one of the player's waystones; anchor blocks are removed by breaking them. */
  public boolean removeWaystone(PlayerRef p, RiftAnchors.Anchor waystone) {
    boolean removed = waystone.blockless() && waystone.owner().equals(p.uuid()) && store().remove(waystone);
    if (removed && waystone.waystone() != null) {
      AnchorPort.current().find(WAYSTONE_CHANNEL, waystoneKey(p.uuid(), waystone.waystone())).ifPresent(Anchor::remove);
    }
    return removed;
  }

  /** The key of the persistent anchor that shows one owner's waystone. */
  private static String waystoneKey(UUID owner, String waystone) {
    return owner + ":" + waystone;
  }

  /**
   * Sends {@code items} into the containers beside the player's anchor {@code target}, at the same price and reach as
   * a send between anchors: one plain ender pearl per started group of stacks, the other dimension only from the
   * cross-dimension level, and only into containers the player may open. {@code rest} gets, on the player's thread,
   * whatever did not arrive, everything when the delivery was refused.
   */
  public void deliver(PlayerRef p, RiftAnchors.Anchor target, List<ItemRef> items, Consumer<List<ItemRef>> rest) {
    int level = getActiveLevel(p);
    Loc targetLoc = target.location();
    int perPearl = Math.max(1, getConfig().stacksPerPearl);
    int pearls = (items.size() + perPearl - 1) / perPearl;
    if (items.isEmpty() || level <= 0 || targetLoc == null || target.blockless()
        || !store().of(p.uuid()).contains(target) || !reaches(p, target, level)
        || RiftPearls.plainPearls(p) < pearls) {
      rest.accept(items);
      return;
    }
    int before = RiftPearls.plainPearls(p);
    if (!RiftPearls.payPlainPearls(this, p, "send", pearls)) {
      rest.accept(items);
      return;
    }
    int paid = Math.max(0, before - RiftPearls.plainPearls(p));
    Loc spill = targetLoc.add(0.5D, 1D, 0.5D);
    if (RiftFidelity.flies()) {
      for (ItemRef item : items) {
        RiftFidelity.intoTear(this, item, RiftFidelity.hand(p), p.eyeLocation().add(p.eyeLocation().direction()), p);
      }
      if (p.world().equals(targetLoc.world())) {
        RiftFidelity.tear(this, spill, p);
      }
    }
    Chunks.load(targetLoc, () -> {
      if (!AdaptApi.scheduler().runAt(targetLoc, () -> {
        List<ItemRef> left = items;
        for (BlockRef container : ownContainers(p, targetLoc)) {
          left = RiftItemMoves.put(container.container(), left);
        }
        List<ItemRef> back = left;
        boolean none = RiftItemMoves.total(back) >= RiftItemMoves.total(items);
        returned(p, spill, back, () -> {
          if (none) {
            refund(p, paid);
          } else {
            addStat(p, "rift.pocket-realm.items-sent", RiftItemMoves.total(items) - RiftItemMoves.total(back));
          }
          rest.accept(back);
        });
      })) {
        returned(p, spill, items, () -> {
          refund(p, paid);
          rest.accept(items);
        });
      }
    });
  }

  /** Runs {@code onPlayer} on the player's thread; if they left meanwhile, {@code items} drop at {@code spill}. */
  private static void returned(PlayerRef p, Loc spill, List<ItemRef> items, Runnable onPlayer) {
    Runnable drop = () -> AdaptApi.scheduler().runAt(spill, () -> RiftItemMoves.drop(spill, items));
    if (!p.isOnline() || !AdaptApi.scheduler().runEntity(p, onPlayer, drop)) {
      drop.run();
    }
  }

  /** Whether the player's level reaches {@code anchor}: always in their own world, elsewhere from the cross-dimension level. */
  boolean reaches(PlayerRef p, RiftAnchors.Anchor anchor, int level) {
    if (anchor.worldId().equals(p.world().uid())) {
      return true;
    }
    WaystoneRules rules = anchor.blockless() ? waystoneRules(p) : null;
    return rules == null ? level >= getConfig().crossDimensionLevel : rules.crossDimension().test(p);
  }

  /** Starts the channel to {@code target}; it breaks on damage and costs its pearls only when the player leaves. */
  void travel(PlayerRef p, RiftAnchors.Anchor target) {
    int level = getActiveLevel(p);
    if (level <= 0 || !reaches(p, target, level) || trips.containsKey(p.uuid()) || doorwayTrips.contains(p.uuid())) {
      return;
    }
    if (target.blockless() && !keepsWaystones(p)) {
      fizzle(p);
      return;
    }
    int pearls = Math.max(0, getConfig().pearlsPerTrip);
    if (RiftPearls.plainPearls(p) < pearls) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.no_pearl"), "count", pearls);
      fizzle(p);
      return;
    }
    WaystoneRules rules = target.blockless() ? waystoneRules(p) : null;
    int ticks = rules == null ? getChannelTicks(level) : (int) Math.max(1L, rules.channelMillis().applyAsLong(p) / 50L);
    if (RiftDoorway.available()) {
      travelThroughDoorway(p, target, ticks);
      return;
    }
    FxTimeline fx = RiftGate.channelFx(this, p, ticks);
    Trip trip = new Trip(target, fx);
    trips.put(p.uuid(), trip);
    if (!AdaptApi.scheduler().runEntity(p, () -> arriveChecked(p, trip), ticks)) {
      trips.remove(p.uuid(), trip);
      fx.cancel();
    }
  }

  /**
   * A trip where doorways can stand: the landing is found first, then a doorway forms at the player and at the anchor
   * or waystone over the channel, and the player walks through; pets and other players may follow while it is open.
   */
  private void travelThroughDoorway(PlayerRef p, RiftAnchors.Anchor target, int ticks) {
    Loc anchorLoc = store().of(p.uuid()).contains(target) ? target.location() : null;
    if (anchorLoc == null || !doorwayTrips.add(p.uuid())) {
      blocked(p);
      return;
    }
    Chunks.load(anchorLoc, () -> {
      if (!AdaptApi.scheduler().runAt(anchorLoc, () -> {
        charge(anchorLoc, ticks);
        Loc landing = target.blockless() ? waystoneLanding(p, anchorLoc) : anchorLanding(anchorLoc);
        AdaptApi.scheduler().runEntity(p, () -> openDoorway(p, landing, ticks));
      })) {
        doorwayTrips.remove(p.uuid());
        AdaptApi.scheduler().runEntity(p, () -> blocked(p));
      }
    });
  }

  /** The registered anchor's shard spins up over the channel and settles once the doorway has had its time. */
  private void charge(Loc anchorLoc, int ticks) {
    BlockRef block = anchorLoc.world().blockAt(anchorLoc.blockPos());
    if (!RiftDeclarations.RIFT_ANCHOR.is(block)) {
      return;
    }
    int steps = 4;
    for (int step = 1; step <= steps; step++) {
      int value = step;
      AdaptApi.scheduler().runAt(anchorLoc, () -> RiftDeclarations.RIFT_ANCHOR.setState(block, "charge", value),
          Math.max(1, (ticks * (step - 1)) / steps));
    }
    AdaptApi.scheduler().runAt(anchorLoc, () -> RiftDeclarations.RIFT_ANCHOR.setState(block, "charge", 0),
        Math.max(1, ticks + Math.max(20, getConfig().doorwayOpenTicks)));
  }

  /** The doorway's pearls are paid once, by whoever crosses first; a doorway nobody crosses costs nothing. */
  private void openDoorway(PlayerRef p, @Nullable Loc landing, int ticks) {
    if (landing == null || !p.isOnline()) {
      doorwayTrips.remove(p.uuid());
      blocked(p);
      return;
    }
    Vec3 facing = p.location().direction().withY(0D);
    Loc near = facing.lengthSquared() > 1.0E-6D ? p.location().add(facing.normalize().multiply(1.5D)) : p.location();
    AtomicBoolean paid = new AtomicBoolean();
    RiftDoorway doorway = RiftDoorway.open(p, near, landing, ticks, Math.max(20, getConfig().doorwayOpenTicks),
        (EntityRef follower) -> follower instanceof PlayerRef || isProtectedFriendlyOwned(p.uuid(), follower),
        (PlayerRef caster) -> {
          doorwayTrips.remove(caster.uuid());
          depart(caster, landing, paid);
        },
        () -> doorwayTrips.remove(p.uuid()),
        () -> payTrip(p, paid));
    if (doorway == null) {
      doorwayTrips.remove(p.uuid());
      blocked(p);
    }
  }

  private void arriveChecked(PlayerRef p, Trip trip) {
    if (!trips.remove(p.uuid(), trip) || !p.isOnline() || !hasActiveAdaptation(p)) {
      return;
    }
    RiftAnchors.Anchor target = trip.target();
    Loc anchorLoc = store().of(p.uuid()).contains(target) ? target.location() : null;
    if (anchorLoc == null) {
      blocked(p);
      return;
    }
    Chunks.load(anchorLoc, () -> {
      if (!AdaptApi.scheduler().runAt(anchorLoc, () -> {
        Loc landing = target.blockless() ? waystoneLanding(p, anchorLoc) : anchorLanding(anchorLoc);
        AdaptApi.scheduler().runEntity(p, () -> {
          if (landing != null) {
            depart(p, landing, new AtomicBoolean());
          } else {
            blocked(p);
          }
        });
      })) {
        AdaptApi.scheduler().runEntity(p, () -> blocked(p));
      }
    });
  }

  /** The spot on top of the anchor block, or null when it is gone or covered. */
  private @Nullable Loc anchorLanding(Loc anchorLoc) {
    BlockRef anchor = anchorLoc.world().blockAt(anchorLoc);
    boolean clear = store().at(anchor) != null && anchor.relative(BlockFace.UP).isPassable()
        && anchor.relative(BlockFace.UP, 2).isPassable();
    return clear ? anchorLoc.add(0.5D, 1D, 0.5D) : null;
  }

  /**
   * The nearest safe stand in the waystone's column, searched up then down from where it was recorded, else on the
   * column's highest block, for a structure recorded from the air; null when neither is safe.
   */
  private @Nullable Loc waystoneLanding(PlayerRef p, Loc spot) {
    for (int step = 0; step <= WAYSTONE_SEARCH * 2; step++) {
      int dy = (step + 1) / 2 * (step % 2 == 0 ? -1 : 1);
      Loc feet = spot.add(0.5D, dy, 0.5D);
      if (standable(p, feet)) {
        return feet;
      }
    }
    Loc top = new Loc(spot.world(), spot.blockX() + 0.5D, spot.world().highestBlockY(spot.blockX(), spot.blockZ()) + 1D,
        spot.blockZ() + 0.5D);
    return standable(p, top) ? top : null;
  }

  private static boolean standable(PlayerRef p, Loc feet) {
    return !feet.world().blockAt(feet.add(0D, -1D, 0D)).isPassable() && RiftBlinkPath.isSafeDestination(feet, p.height());
  }

  /** While {@code keeper} holds for a player, they may travel to their waystones; the Waystones signature adds one. */
  public static void addWaystoneKeeper(Predicate<PlayerRef> keeper) {
    WAYSTONE_KEEPERS.add(keeper);
  }

  public static void removeWaystoneKeeper(Predicate<PlayerRef> keeper) {
    WAYSTONE_KEEPERS.remove(keeper);
  }

  private static boolean keepsWaystones(PlayerRef p) {
    for (Predicate<PlayerRef> keeper : WAYSTONE_KEEPERS) {
      if (keeper.test(p)) {
        return true;
      }
    }
    return false;
  }

  /** Pays the trip's pearls unless {@code paid} says they were paid already; false when the player cannot pay. */
  private boolean payTrip(PlayerRef p, AtomicBoolean paid) {
    if (paid.get()) {
      return true;
    }
    int pearls = Math.max(0, getConfig().pearlsPerTrip);
    if (pearls > 0 && !RiftPearls.payPlainPearls(this, p, "trip", pearls)) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.no_pearl"), "count", pearls);
      return false;
    }
    paid.set(true);
    return true;
  }

  private void depart(PlayerRef p, Loc landing, AtomicBoolean paid) {
    if (!p.isOnline()) {
      return;
    }
    Loc origin = p.location();
    Loc destination = Integrations.announceTeleport(p, this, origin, landing.withRotation(origin.yaw(), origin.pitch()))
        .orElse(null);
    if (destination == null || !canInteract(p, destination) || !checkRegion(p, destination)) {
      fizzle(p);
      return;
    }
    if (!payTrip(p, paid)) {
      fizzle(p);
      return;
    }
    CompletableFuture<Boolean> teleport;
    try {
      RiftTeleports.travelling(p, destination);
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("PocketRealm failed", error);
      return;
    }
    if (teleport == null) {
      return;
    }
    teleport.whenComplete((Boolean success, Throwable failure) -> {
      if (failure != null) {
        AdaptApi.log().error("PocketRealm failed", failure);
      }
      if (Boolean.TRUE.equals(success) && failure == null) {
        AdaptApi.scheduler().runEntity(p, () -> {
          RiftGate.arrivalFx(this, p, origin, p.location());
          addStat(p, "rift.teleports", 1);
          addStat(p, "rift.pocket-realm.anchor-trips", 1);
          cue(p, MutationCue.BOON);
        });
      }
    });
  }

  /** Opens the first container beside {@code target} for a player standing at {@code here}. */
  void openContainer(PlayerRef p, RiftAnchors.Anchor here, RiftAnchors.Anchor target) {
    Loc targetLoc = usable(p, here, target);
    if (targetLoc == null) {
      return;
    }
    Chunks.load(targetLoc, () -> AdaptApi.scheduler().runAt(targetLoc, () -> {
      BlockRef anchor = targetLoc.world().blockAt(targetLoc);
      List<BlockRef> containers = store().at(anchor) != null ? containersBeside(anchor) : List.of();
      AdaptApi.scheduler().runEntity(p, () -> {
        if (containers.isEmpty()) {
          say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.no_container"));
          fizzle(p);
          return;
        }
        remote.open(p, containers.getFirst().location(), this::hasActiveAdaptation);
      });
    }));
  }

  /**
   * Moves whole stacks from the containers beside {@code here} into the containers beside {@code target}, one plain
   * ender pearl per started group of stacks taken; what does not fit goes back, and a send that delivers nothing
   * refunds its pearls.
   */
  void send(PlayerRef p, RiftAnchors.Anchor here, RiftAnchors.Anchor target) {
    Loc hereLoc = here.location();
    Loc targetLoc = usable(p, here, target);
    if (hereLoc == null || targetLoc == null) {
      return;
    }
    int perPearl = Math.max(1, getConfig().stacksPerPearl);
    int wanted = (int) Math.min(Math.max(1, getConfig().sendStacksMax), (long) RiftPearls.plainPearls(p) * perPearl);
    if (wanted <= 0) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.no_pearl"), "count", 1);
      fizzle(p);
      return;
    }
    AdaptApi.scheduler().runAt(hereLoc, () -> {
      List<ItemRef> moving = new ArrayList<>();
      for (BlockRef container : ownContainers(p, hereLoc)) {
        moving.addAll(RiftItemMoves.takeStacks(container.container(), wanted - moving.size()));
      }
      if (moving.isEmpty()) {
        AdaptApi.scheduler().runEntity(p, () -> say(p, TextFormat.GRAY, Text.key("adapt.tool.rift.anchor.nothing")));
        return;
      }
      Runnable putBack = () -> AdaptApi.scheduler().runAt(hereLoc, () -> giveBack(p, hereLoc, moving));
      if (!AdaptApi.scheduler().runEntity(p, () -> charge(p, hereLoc, targetLoc, moving, perPearl), putBack)) {
        putBack.run();
      }
    });
  }

  private void charge(PlayerRef p, Loc hereLoc, Loc targetLoc, List<ItemRef> moving, int perPearl) {
    int pearls = (moving.size() + perPearl - 1) / perPearl;
    int before = RiftPearls.plainPearls(p);
    if (!RiftPearls.payPlainPearls(this, p, "send", pearls)) {
      say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.no_pearl"), "count", pearls);
      fizzle(p);
      AdaptApi.scheduler().runAt(hereLoc, () -> giveBack(p, hereLoc, moving));
      return;
    }
    deliver(p, hereLoc, targetLoc, moving, Math.max(0, before - RiftPearls.plainPearls(p)));
  }

  private void deliver(PlayerRef p, Loc hereLoc, Loc targetLoc, List<ItemRef> moving, int paid) {
    Chunks.load(targetLoc, () -> {
      boolean scheduled = AdaptApi.scheduler().runAt(targetLoc, () -> {
        List<ItemRef> left = moving;
        for (BlockRef container : ownContainers(p, targetLoc)) {
          left = RiftItemMoves.put(container.container(), left);
        }
        int sent = RiftItemMoves.total(moving) - RiftItemMoves.total(left);
        List<ItemRef> back = left;
        AdaptApi.scheduler().runAt(hereLoc, () -> giveBack(p, hereLoc, back));
        AdaptApi.scheduler().runEntity(p, () -> {
          if (sent <= 0) {
            refund(p, paid);
            say(p, TextFormat.GRAY, Text.key("adapt.tool.rift.anchor.nothing"));
            return;
          }
          HudStatus.show(p, TextFormat.AQUA + Text.key("adapt.tool.rift.anchor.sent").withMarkup("count", String.valueOf(sent)).resolve());
          addStat(p, "rift.pocket-realm.items-sent", sent);
          cue(p, MutationCue.WORK);
        });
      });
      if (!scheduled) {
        AdaptApi.scheduler().runAt(hereLoc, () -> giveBack(p, hereLoc, moving));
        AdaptApi.scheduler().runEntity(p, () -> refund(p, paid));
      }
    });
  }

  /** Gives back {@code pearls} plain ender pearls a send took; what does not fit drops at the player. */
  private static void refund(PlayerRef p, int pearls) {
    if (pearls <= 0) {
      return;
    }
    for (ItemRef leftover : p.inventory().addItem(AdaptApi.platform().host().items().create(ENDER_PEARL, pearls))) {
      p.world().dropItemNaturally(p.location().position(), leftover);
    }
  }

  private void giveBack(PlayerRef p, Loc hereLoc, List<ItemRef> items) {
    List<ItemRef> left = items;
    for (BlockRef container : ownContainers(p, hereLoc)) {
      left = RiftItemMoves.put(container.container(), left);
    }
    RiftItemMoves.drop(hereLoc.add(0D, 1D, 0D), left);
  }

  /** The target's corner when the player stands at their own anchor {@code here} and reaches {@code target}. */
  private @Nullable Loc usable(PlayerRef p, RiftAnchors.Anchor here, RiftAnchors.Anchor target) {
    int level = getActiveLevel(p);
    Loc hereLoc = here.location();
    Loc targetLoc = target.location();
    List<RiftAnchors.Anchor> owned = store().of(p.uuid());
    if (level <= 0 || hereLoc == null || targetLoc == null || target.blockless() || !owned.contains(here)
        || !owned.contains(target)
        || !reaches(p, target, level) || !hereLoc.sameWorld(p.location())
        || hereLoc.add(0.5D, 0.5D, 0.5D).distance(p.location()) > ANCHOR_REACH) {
      fizzle(p);
      return null;
    }
    return targetLoc;
  }

  /** The containers beside the anchor at {@code anchorLoc} that the player may open; empty when it is no anchor. */
  private List<BlockRef> ownContainers(PlayerRef p, Loc anchorLoc) {
    BlockRef anchor = anchorLoc.world().blockAt(anchorLoc);
    if (store().at(anchor) == null) {
      return List.of();
    }
    List<BlockRef> usable = new ArrayList<>();
    for (BlockRef container : containersBeside(anchor)) {
      if (remote.canOpen(p, ProtectionProbes.containerBlocks(container, true), container.location())) {
        usable.add(container);
      }
    }
    return usable;
  }

  private List<BlockRef> containersBeside(BlockRef anchor) {
    List<BlockRef> containers = new ArrayList<>();
    for (BlockFace face : SIDES) {
      BlockRef side = anchor.relative(face);
      InventoryRef inventory = side.container();
      if (inventory != null && ItemKinds.isStorage(side.state())) {
        containers.add(side);
      }
    }
    return containers;
  }

  private void blocked(PlayerRef p) {
    say(p, TextFormat.RED, Text.key("adapt.tool.rift.anchor.blocked"));
    fizzle(p);
  }

  private void fizzle(PlayerRef p) {
    if (p.isOnline()) {
      RiftGate.failureFx(this, p);
    }
  }

  private void say(PlayerRef p, TextFormat color, Text key) {
    HudStatus.show(p, color + key.resolve());
  }

  private void say(PlayerRef p, TextFormat color, Text key, String placeholder, int number) {
    HudStatus.show(p, color + key.with(placeholder, number).resolve());
  }

  private RiftAnchors store() {
    RiftAnchors loaded = anchors;
    if (loaded == null) {
      synchronized (this) {
        if (anchors == null) {
          anchors = RiftAnchors.load();
          anchors.onLost(PocketRealm::anchorLost);
        }
        loaded = anchors;
      }
    }
    return loaded;
  }

  private boolean armed(PlayerRef player) {
    return RiftVoidMagnet.held(player) || preference(player, RiftVoidMagnet.CONTROL) == RiftVoidMagnet.Control.ARMED;
  }

  public double getPullRadius(int level) {
    return RiftVoidMagnet.boundedRadius(getConfig().pullRadiusBase + (level * getConfig().pullRadiusPerLevel));
  }

  int getPullItems(int level) {
    return RiftVoidMagnet.boundedItemLimit(getConfig().pullItemsBase + (level * getConfig().pullItemsPerLevel));
  }

  int getAnchors(int level) {
    return Math.max(1, Math.min(16, getConfig().anchorsBase + (level * getConfig().anchorsPerLevel)));
  }

  int getChannelTicks(int level) {
    long millis = getConfig().channelMillisBase - (level * getConfig().channelMillisPerLevel);
    return (int) Math.max(10L, millis / 50L);
  }

  private record Trip(RiftAnchors.Anchor target, FxTimeline fx) {
  }

  @ConfigDescription("Open your ender chest anywhere, pull nearby drops into it, refill placed blocks from it, and travel and send items between Rift Anchors.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Ticks a trip's doorway stands open after its channel, where doorways can stand.", impact = "Higher values give the player and followers longer to walk through.")
    int doorwayOpenTicks = 200;
    @ConfigDoc(value = "Time between two ender chest openings, in milliseconds.", impact = "Lower values allow reopening sooner.")
    long openCooldownMillis = 1000;
    @ConfigDoc(value = "Drop pull radius before level scaling, in blocks.", impact = "Higher values pull drops from farther; capped at 16.")
    double pullRadiusBase = 6;
    @ConfigDoc(value = "Drop pull radius added per level, in blocks.", impact = "Higher values reward higher levels more.")
    double pullRadiusPerLevel = 2;
    @ConfigDoc(value = "Separate drops pulled per pulse before level scaling.", impact = "Higher values clear more drops at once; capped at 32.")
    double pullItemsBase = 12;
    @ConfigDoc(value = "Separate drops pulled per pulse added per level.", impact = "Higher values reward higher levels more.")
    double pullItemsPerLevel = 6;
    @ConfigDoc(value = "Ticks between two pull pulses.", impact = "Lower values pull more often.")
    int pullPulseTicks = 10;
    @ConfigDoc(value = "Most blocks moved into your hand after each placement.", impact = "Higher values refill fuller stacks.")
    int refillAmount = 64;
    @ConfigDoc(value = "Rift Anchors a player may place before level scaling.", impact = "Higher values allow more anchors; capped at 16.")
    int anchorsBase = 1;
    @ConfigDoc(value = "Rift Anchors added per level.", impact = "Higher values reward higher levels more.")
    int anchorsPerLevel = 1;
    @ConfigDoc(value = "Channel before an anchor trip, before level scaling, in milliseconds.", impact = "Higher values make every trip slower.")
    long channelMillisBase = 3500;
    @ConfigDoc(value = "Channel time taken off per level, in milliseconds.", impact = "Higher values make high-level trips faster; never below half a second.")
    long channelMillisPerLevel = 500;
    @ConfigDoc(value = "Level from which anchors in other dimensions can be reached.", impact = "Lower values open other dimensions sooner.")
    int crossDimensionLevel = 3;
    @ConfigDoc(value = "Plain ender pearls spent per anchor trip.", impact = "Higher values make trips cost more.")
    int pearlsPerTrip = 1;
    @ConfigDoc(value = "Stacks sent between anchors per plain ender pearl.", impact = "Higher values make sending cheaper.")
    int stacksPerPearl = 4;
    @ConfigDoc(value = "Most stacks moved by one send.", impact = "Higher values empty bigger storage in one send.")
    int sendStacksMax = 54;
  }
}
