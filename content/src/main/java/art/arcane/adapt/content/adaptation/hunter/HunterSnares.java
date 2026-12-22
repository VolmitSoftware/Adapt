package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/**
 * Placed snares that root hostile mobs crossing them, kept per owning adaptation. With captures, an animal or neutral
 * mob that crosses one is caught instead and the snare is spent.
 */
public final class HunterSnares {
  public static final Id TRIPWIRE_HOOK = Id.minecraft("tripwire_hook");
  private static final DataKey<Byte> SNARE_ITEM_KEY = DataKey.adapt("hunter-snare-item", DataCodecs.BYTE);
  /** Big hostiles the BOSS trait misses on Bukkit and mod loaders alike. */
  private static final Set<Id> ROOT_IMMUNE = Set.of(Id.minecraft("warden"), Id.minecraft("elder_guardian"),
      Id.minecraft("wither"), Id.minecraft("ender_dragon"));
  private final Adaptation<?> owner;
  /** Told the owner and the mob each time any hunter snare roots or catches something. */
  public static final List<BiConsumer<PlayerRef, LivingRef>> CATCH_LISTENERS = new CopyOnWriteArrayList<>();
  /** Tests that light a placed snare block's ember state for its owner, as Ember Snare does in the Nether. */
  public static final List<BiPredicate<PlayerRef, Loc>> EMBER = new CopyOnWriteArrayList<>();
  private final BiConsumer<PlayerRef, LivingRef> onSnared;
  private final List<Snare> snares = new CopyOnWriteArrayList<>();
  private final Levels levels;
  private final Capture capture;
  private volatile Settings lastSettings;

  public HunterSnares(Adaptation<?> owner, BiConsumer<PlayerRef, LivingRef> onSnared, Levels levels) {
    this(owner, onSnared, levels, null);
  }

  public HunterSnares(Adaptation<?> owner, BiConsumer<PlayerRef, LivingRef> onSnared, Levels levels, Capture capture) {
    this.owner = owner;
    this.onSnared = onSnared.andThen((PlayerRef trapper, LivingRef caught) -> CATCH_LISTENERS.forEach((BiConsumer<PlayerRef, LivingRef> listener) -> listener.accept(trapper, caught)));
    this.levels = levels;
    this.capture = capture;
  }

  /** Charges and root ticks a snare set at a level gets. */
  public record Levels(IntUnaryOperator chargesForLevel, IntUnaryOperator rootTicksForLevel) {
  }

  /** What one crafted snare adds to its own catches, root ticks and trigger radius. */
  public record Stamp(int catches, int rootTicks, double radius) {
    public static final Stamp NONE = new Stamp(0, 0, 0D);
  }

  /**
   * The snares that place for the player now: Stalker's Trail's when held, which stands in for Snare Line, else Snare
   * Line's. Null with neither.
   */
  public static @Nullable HunterSnares of(PlayerRef owner) {
    if (AdaptApi.content().adaptation(StalkersTrail.ID).orElse(null) instanceof StalkersTrail stalkers
        && stalkers.isEnabled() && stalkers.getActiveLevel(owner) > 0) {
      return stalkers.snares();
    }
    if (AdaptApi.content().adaptation(HunterSnareLine.ID).orElse(null) instanceof HunterSnareLine line
        && line.isEnabled() && line.getActiveLevel(owner) > 0) {
      return line.snares();
    }
    return null;
  }

  /** The snares {@code ownerId} has placed here, stakes left out. */
  public List<Snare> owned(UUID ownerId) {
    List<Snare> owned = new ArrayList<>();
    for (Snare snare : snares) {
      if (snare.owner.equals(ownerId) && !snare.stake) {
        owned.add(snare);
      }
    }
    return owned;
  }

  /** Where caught creatures go, how long a snare at a level holds one, and how many one trapper may keep. */
  public record Capture(HunterCaptures captures, IntUnaryOperator holdTicksForLevel, IntSupplier maxPerPlayer) {
  }

  public record Settings(double triggerRadius, int rootAmplifier, long rearmBufferMillis, long snareLifetimeTicks,
                         int maxSnaresPerPlayer, int maxActiveSnares, int maxTargetsPerScan) {
  }

  /** A hostile mob a snare may root. */
  public static boolean rootable(EntityRef entity) {
    return entity instanceof LivingRef && entity.has(EntityTrait.MONSTER) && !rootImmune(entity);
  }

  /** Bosses, wardens and elder guardians shrug off every snare. */
  public static boolean rootImmune(EntityRef entity) {
    return entity.has(EntityTrait.BOSS) || ROOT_IMMUNE.contains(entity.type());
  }

  public static double rootSpeedScalar(int amplifier) {
    return -Math.min(1.0D, 0.15D * (Math.max(0, amplifier) + 1.0D));
  }

  public static ItemRef buildSnareItem(int amount) {
    boolean registered = Declarations.registered();
    ItemRef item = registered ? HunterSnareLine.ITEM.create(amount) : AdaptApi.platform().host().items().create(TRIPWIRE_HOOK, amount);
    item.setDisplayName(TextFormat.GREEN + Text.key("adapt.hunter.snare_line.item").resolve());
    item.data().set(SNARE_ITEM_KEY, (byte) 1);
    if (!registered) {
      ItemArt.applyLook(item, "snare_line");
    }
    return item;
  }

  public static boolean isSnareItem(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    return HunterSnareLine.ITEM.id().equals(item.type()) || item.type().equals(TRIPWIRE_HOOK) && item.data().has(SNARE_ITEM_KEY);
  }

  /** Places a snare from the clicked snare item and returns true when one was set. Charges and root ticks follow the placer's level. */
  public boolean place(PlayerInteractEvent e, Settings settings) {
    lastSettings = settings;
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.clickedBlock() == null) {
      return false;
    }

    Hand handSlot = e.hand();
    if (handSlot == null) {
      return false;
    }

    PlayerRef p = e.player();
    ItemRef hand = handSlot == Hand.OFF_HAND ? p.inventory().offHand() : p.inventory().mainHand();
    if (!isSnareItem(hand)) {
      return false;
    }
    if (BlockClicks.opensBlock(e)) {
      e.setUseItem(UseResult.DENY);
      return false;
    }

    boolean blockUseDenied = e.useBlock() == UseResult.DENY;
    e.setCancelled(true);
    if (!owner.hasActiveAdaptation(p)) {
      HudStatus.show(p, TextFormat.RED + Text.key("adapt.hunter.snare_line.needs").resolve());
      return false;
    }
    if (owner.preferenceEnabled(p, HunterPreferences.SNEAK) && !p.isSneaking()) {
      return false;
    }

    if (blockUseDenied) {
      return false;
    }

    BlockRef clicked = e.clickedBlock();
    Loc snareLocation = clicked.location().add(0.5D, 1.0D, 0.5D);
    if (!owner.canInteract(p, snareLocation) || !owner.canBlockPlace(p, snareLocation)) {
      return false;
    }

    if (countOwned(p.uuid()) >= Math.max(1, settings.maxSnaresPerPlayer())) {
      HunterSnareLine.snareLimitFx(owner, p);
      return false;
    }
    if (snares.size() >= Math.max(1, settings.maxActiveSnares())) {
      return false;
    }

    consumeSnareItem(p, handSlot, hand);
    set(p, snareLocation, Stamp.NONE, settings);
    return true;
  }

  /**
   * Sets a snare in the block {@code at} without a click, as a thrown snare landing does, when the player may place a
   * block there. The stamp raises this snare's catches, root ticks and radius. At the per-player cap the oldest snare
   * is taken down to make room.
   */
  public boolean place(PlayerRef player, BlockRef at, Stamp stamp, Settings settings) {
    lastSettings = settings;
    Loc snareLocation = at.location().add(0.5D, 0D, 0.5D);
    if (owner.getActiveLevel(player) <= 0 || !owner.canBlockPlace(player, snareLocation)) {
      return false;
    }
    List<Snare> owned = owned(player.uuid());
    for (int index = 0; index <= owned.size() - Math.max(1, settings.maxSnaresPerPlayer()); index++) {
      Snare oldest = owned.get(index);
      if (snares.remove(oldest)) {
        emitSnareBreak(oldest);
      }
    }
    if (snares.size() >= Math.max(1, settings.maxActiveSnares())) {
      return false;
    }
    set(player, snareLocation, stamp, settings);
    return true;
  }

  /**
   * Stakes a marker snare, not a block, at {@code at}: it roots up to {@code catches} rootable creatures crossing it
   * for {@code rootTicks} each, ignores players, and lasts {@code lifeTicks}. Refused where the owner may not place a
   * block. Stakes clear on logout and shutdown like snares and do not count toward the snare cap.
   */
  public boolean stake(PlayerRef owner, Loc at, int catches, int lifeTicks, int rootTicks) {
    Settings settings = lastSettings;
    if (catches <= 0 || lifeTicks <= 0 || !this.owner.canBlockPlace(owner, at)
        || (settings != null && snares.size() >= Math.max(1, settings.maxActiveSnares()))) {
      return false;
    }
    snares.add(new Snare(this, owner.uuid(), at, catches, rootTicks, this.owner.getActiveLevel(owner),
        System.currentTimeMillis() + lifeTicks * 50L, false, true, 0D));
    return true;
  }

  /**
   * Springs {@code snare} on {@code creature} as if it walked in: a hostile is rooted under the snare's rules, a
   * capturable animal is caught, and one charge is spent. Runs on the creature's thread. False when nothing sprang.
   */
  public boolean catchMob(PlayerRef owner, Snare snare, LivingRef creature) {
    if (snare.home != this) {
      return snare.home.catchMob(owner, snare, creature);
    }
    Settings settings = lastSettings;
    if (settings == null || !snare.owner.equals(owner.uuid()) || !snares.contains(snare) || snare.charges.get() <= 0) {
      return false;
    }
    if (!snare.stake && canCatch(snare, creature)) {
      return catchCreature(snare, creature, settings);
    }
    return rootable(creature) && rootMonster(snare, creature, settings);
  }

  private void set(PlayerRef p, Loc snareLocation, Stamp stamp, Settings settings) {
    int level = owner.getActiveLevel(p);
    long now = System.currentTimeMillis();
    Snare snare = new Snare(
        this,
        p.uuid(),
        snareLocation,
        levels.chargesForLevel().applyAsInt(level) + Math.max(0, stamp.catches()),
        levels.rootTicksForLevel().applyAsInt(level) + Math.max(0, stamp.rootTicks()),
        level,
        now + (settings.snareLifetimeTicks() * 50L),
        placeBlock(p, snareLocation, settings.snareLifetimeTicks()),
        false,
        Math.max(0D, stamp.radius()));
    snares.add(snare);
    publishSnares(p.uuid(), settings);

    HunterSnareLine.snarePlacedFx(owner, snareLocation, settings.triggerRadius() + snare.radiusBonus);
  }

  public boolean isEmpty() {
    return snares.isEmpty();
  }

  public void forget(UUID playerId) {
    for (Snare snare : snares) {
      if (snare.owner.equals(playerId) && snares.remove(snare)) {
        emitSnareBreak(snare);
      }
    }
  }

  /** Ends every snare and takes its block down, for when the ability stops running. */
  public void clear() {
    for (Snare snare : snares) {
      if (snares.remove(snare)) {
        emitSnareBreak(snare);
      }
    }
  }

  public void tick(Settings settings) {
    lastSettings = settings;
    long now = System.currentTimeMillis();
    for (Snare snare : snares) {
      if (snare.expiresAt <= now || snare.charges.get() <= 0) {
        if (snares.remove(snare)) {
          emitSnareBreak(snare);
          publishSnares(snare.owner, settings);
        }
        continue;
      }
      AdaptApi.scheduler().runAt(snare.location, () -> scanSnare(snare, now, settings));
    }
  }

  private void consumeSnareItem(PlayerRef p, Hand handSlot, ItemRef hand) {
    int remaining = hand.amount() - 1;
    ItemRef replacement = remaining <= 0 ? AdaptApi.platform().host().items().empty() : hand.copyWithAmount(remaining);
    if (handSlot == Hand.OFF_HAND) {
      p.inventory().setOffHand(replacement);
    } else {
      p.inventory().setMainHand(replacement);
    }
  }

  private int countOwned(UUID playerId) {
    int count = 0;
    for (Snare snare : snares) {
      if (snare.owner.equals(playerId) && !snare.stake) {
        count++;
      }
    }
    return count;
  }

  private void publishSnares(UUID playerId, Settings settings) {
    if (!HudStatus.capable(playerId)) {
      return;
    }
    int count = countOwned(playerId);
    if (count <= 0) {
      HudStatus.clear(playerId, owner, HudGlyph.CHARGES);
      return;
    }
    HudStatus.charges(playerId, owner, count, Math.max(1, settings.maxSnaresPerPlayer()));
  }

  private void scanSnare(Snare snare, long scheduledAt, Settings settings) {
    WorldRef world = snare.location.world();
    if (world == null || !snares.contains(snare) || snare.charges.get() <= 0) {
      return;
    }

    if (snare.block && !HunterFidelity.SNARE.is(world.blockAt(snare.location))) {
      if (snares.remove(snare)) {
        emitSnareBreak(snare);
        publishSnares(snare.owner, settings);
      }
      return;
    }

    double radius = settings.triggerRadius() + snare.radiusBonus;
    if (!snare.block) {
      HunterSnareLine.snareArmedFx(owner, snare.location, radius);
    }

    int budget = Math.max(1, settings.maxTargetsPerScan());
    int scheduled = 0;
    boolean catching = false;
    for (EntityRef entity : world.nearbyEntities(snare.location.position(), radius, radius, radius)) {
      if (!catching && canCatch(snare, entity)) {
        catching = true;
        LivingRef creature = (LivingRef) entity;
        AdaptApi.scheduler().runEntity(creature, () -> catchCreature(snare, creature, settings));
        continue;
      }
      if (!rootable(entity) || !(entity instanceof LivingRef monster)) {
        continue;
      }
      if (scheduled >= budget || snare.charges.get() <= 0) {
        break;
      }
      Long rearm = snare.rearmUntil.get(monster.uuid());
      if (rearm != null && rearm > scheduledAt) {
        continue;
      }
      scheduled++;
      AdaptApi.scheduler().runEntity(monster, () -> rootMonster(snare, monster, settings));
    }
  }

  private boolean rootMonster(Snare snare, LivingRef monster, Settings settings) {
    if (!monster.isValid() || monster.isDead() || !snares.contains(snare)) {
      return false;
    }

    if (owner.isProtectedFriendlyOwned(snare.owner, monster)) {
      return false;
    }
    if (!snare.tryConsumeCharge()) {
      return false;
    }

    long now = System.currentTimeMillis();
    snare.rearmUntil.put(monster.uuid(), now + (snare.rootDurationTicks * 50L) + settings.rearmBufferMillis());
    if (snare.rootDurationTicks > 0) {
      AdaptAttributeService.get().applyTimed(
          monster,
          owner.getId().toString(),
          "root",
          Attributes.MOVEMENT_SPEED,
          rootSpeedScalar(settings.rootAmplifier()),
          AttributeOperation.ADD_MULTIPLIED_TOTAL,
          snare.rootDurationTicks);
    }
    monster.setVelocity(Vec3.ZERO);

    spring(snare, monster);
    HunterSnareLine.snaredFx(owner, monster);

    PlayerRef player = AdaptApi.platform().host().player(snare.owner);
    if (player != null) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline()) {
          onSnared.accept(player, monster);
        }
      });
    }
    return true;
  }

  private boolean canCatch(Snare snare, EntityRef entity) {
    return capture != null && !snare.stake && entity instanceof LivingRef && HunterCaptures.capturable(entity)
        && !capture.captures().isHeld(entity.uuid()) && !owner.isProtectedFriendlyOwned(snare.owner, entity)
        && capture.captures().count(snare.owner) < Math.max(1, capture.maxPerPlayer().getAsInt());
  }

  private boolean catchCreature(Snare snare, LivingRef creature, Settings settings) {
    PlayerRef trapper = AdaptApi.platform().host().player(snare.owner);
    if (trapper == null || !trapper.isOnline() || !creature.isValid() || creature.isDead() || !canCatch(snare, creature)
        || !owner.canInteract(trapper, creature.location()) || !owner.checkRegion(trapper, creature.location())
        || !snares.remove(snare)) {
      return false;
    }
    if (!capture.captures().hold(snare.owner, creature, capture.holdTicksForLevel().applyAsInt(snare.level),
        capture.maxPerPlayer().getAsInt())) {
      snares.add(snare);
      return false;
    }
    spring(snare, creature);
    HunterSnareLine.snaredFx(owner, creature);
    emitSnareBreak(snare);
    publishSnares(snare.owner, settings);
    AdaptApi.scheduler().runEntity(trapper, () -> {
      if (trapper.isOnline()) {
        onSnared.accept(trapper, creature);
      }
    });
    return true;
  }

  /** The registered snare block at the snare, which removes itself after {@code lifetimeTicks}; false elsewhere. */
  private static boolean placeBlock(PlayerRef owner, Loc location, long lifetimeTicks) {
    WorldRef world = location.world();
    if (world == null || !HunterFidelity.registered()) {
      return false;
    }
    BlockRef block = world.blockAt(location);
    if (!block.isAir() || !HunterFidelity.SNARE.place(block, (int) Math.min(Integer.MAX_VALUE, lifetimeTicks))) {
      return false;
    }
    for (BiPredicate<PlayerRef, Loc> ember : EMBER) {
      if (ember.test(owner, location)) {
        HunterFidelity.SNARE.setState(block, "ember", 1);
        break;
      }
    }
    return true;
  }

  /** Shuts the snare block's jaws on the creature with a snap and a tether back to the block. */
  private void spring(Snare snare, LivingRef creature) {
    if (!snare.block) {
      return;
    }
    AdaptApi.scheduler().runAt(snare.location, () -> {
      BlockRef block = snare.location.world().blockAt(snare.location);
      if (HunterFidelity.SNARE.is(block)) {
        HunterFidelity.SNARE.setState(block, "sprung", 1);
      }
    });
    Fx.cue(owner, creature, new FxCue(HunterFidelity.CUE_SNARE_SNAP, FxArgs.builder()
            .vector("anchor", snare.location.position())
            .integer("ticks", snare.rootDurationTicks)
            .build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, null,
        (FxEmitter emitter) -> emitter.sound(HunterFidelity.SOUND_SNARE_SNAP, 0.8F, 1.0F));
  }

  private void emitSnareBreak(Snare snare) {
    if (snare.block) {
      AdaptApi.scheduler().runAt(snare.location, () -> {
        BlockRef block = snare.location.world().blockAt(snare.location);
        if (HunterFidelity.SNARE.is(block)) {
          HunterFidelity.SNARE.remove(block);
        }
      });
    }
    AdaptApi.scheduler().runAt(snare.location, () -> HunterSnareLine.snareBrokenFx(owner, AdaptApi.platform().host().player(snare.owner), snare.location));
  }

  /** One placed snare or stake: where it is, whose it is and how many catches it has left. */
  public static final class Snare {
    private final HunterSnares home;
    private final UUID owner;
    private final Loc location;
    private final AtomicInteger charges;
    private final int rootDurationTicks;
    private final int level;
    private final long expiresAt;
    private final Map<UUID, Long> rearmUntil;
    private final boolean block;
    private final boolean stake;
    private final double radiusBonus;

    private Snare(HunterSnares home, UUID owner, Loc location, int charges, int rootDurationTicks, int level,
                  long expiresAt, boolean block, boolean stake, double radiusBonus) {
      this.home = home;
      this.block = block;
      this.owner = owner;
      this.location = location;
      this.charges = new AtomicInteger(Math.max(1, charges));
      this.rootDurationTicks = rootDurationTicks;
      this.level = level;
      this.expiresAt = expiresAt;
      this.rearmUntil = new ConcurrentHashMap<>();
      this.stake = stake;
      this.radiusBonus = radiusBonus;
    }

    public UUID owner() {
      return owner;
    }

    public Loc location() {
      return location;
    }

    public int charges() {
      return charges.get();
    }

    public long expiresAt() {
      return expiresAt;
    }

    private boolean tryConsumeCharge() {
      int current = charges.get();
      while (current > 0) {
        if (charges.compareAndSet(current, current - 1)) {
          return true;
        }
        current = charges.get();
      }
      return false;
    }
  }
}
