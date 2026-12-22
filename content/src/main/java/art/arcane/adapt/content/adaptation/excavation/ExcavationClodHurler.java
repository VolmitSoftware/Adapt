package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.BlockFling;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * Digging soft ground with a shovel while a hostile mob is in sight flings the dug block at the nearest one. The block's
 * drop rides the throw and comes back into the digger's inventory; with nobody in range the dig is an ordinary dig.
 */
public class ExcavationClodHurler extends SimpleAdaptation<ExcavationClodHurler.Config> {
  public static final Id ID = Id.adapt("excavation/clod_hurler");
  public static final PlayerPreference<ExcavationPreferences.Trigger> TRIGGER = ExcavationPreferences.trigger("trigger",
      Text.key("adapt.excavation.preferences.excavationclodhurler.trigger"), ExcavationPreferences.Trigger.ALWAYS);
  private static final Id ENCHANT_SHARPNESS = Id.minecraft("sharpness");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Map<String, Double> HEFT = Map.ofEntries(
      Map.entry("snow", 0.4D), Map.entry("snow_block", 0.5D),
      Map.entry("sand", 0.7D), Map.entry("red_sand", 0.7D),
      Map.entry("dirt", 0.8D), Map.entry("farmland", 0.8D), Map.entry("dirt_path", 0.8D),
      Map.entry("coarse_dirt", 0.85D), Map.entry("rooted_dirt", 0.85D), Map.entry("grass_block", 0.85D),
      Map.entry("mycelium", 0.85D), Map.entry("podzol", 0.85D),
      Map.entry("soul_sand", 0.9D), Map.entry("soul_soil", 0.9D),
      Map.entry("mud", 1.0D), Map.entry("muddy_mangrove_roots", 1.0D),
      Map.entry("gravel", 1.15D), Map.entry("clay", 1.25D));

  private static final Map<Object, ThrowHook> THROW_HOOKS = new ConcurrentHashMap<>();
  private static final Map<Object, LaunchListener> LAUNCH_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<Id, ToIntFunction<PlayerRef>> EXTRA_TARGETS = new ConcurrentHashMap<>();
  private static final Map<UUID, Yield> YIELDS = new ConcurrentHashMap<>();
  private static final ThreadLocal<EntityRef[]> LAUNCHING = new ThreadLocal<>();
  private final Map<UUID, Aim> aims = playerState();
  private final Cooldowns cooldowns = cooldowns();
  private final AxeThrow throwing = new AxeThrow(this, cooldowns, new AxeThrow.Rules() {
    @Override
    public AxeThrow.Toss toss(int level, Id axe) {
      return new AxeThrow.Toss(0L, 0D, 0D, true, 0, 0);
    }

    @Override
    public boolean ignorePassiveMobs() {
      return true;
    }

    @Override
    public boolean strikes(UUID ownerId, LivingRef target) {
      return isQuarry(target);
    }

    @Override
    public void thrown(PlayerRef player) {
    }

    @Override
    public void hit(PlayerRef owner, LivingRef target) {
    }

    @Override
    public void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef ball, int flightTicks) {
    }

    @Override
    public void flingFx(PlayerRef owner, Loc spawn, EntityRef ball, BlockStateRef block, int flightTicks) {
      EntityRef[] launching = LAUNCHING.get();
      if (launching != null) {
        launching[0] = ball;
      }
      BlockFling.launchFx(ExcavationClodHurler.this, owner, spawn, ball, block, flightTicks);
    }

    @Override
    public void impactFx(PlayerRef owner, Loc impact, BlockStateRef block) {
      BlockFling.impactFx(ExcavationClodHurler.this, owner, impact, block);
    }

    @Override
    public void breakFx(PlayerRef owner, Loc impact) {
    }

    @Override
    public void hitFx(PlayerRef owner, LivingRef target) {
    }

    @Override
    public int returnTicks() {
      return getConfig().returnTicks;
    }

    @Override
    public void returnFlight(PlayerRef owner, Loc impact, ItemRef item, int ticks) {
      BlockFling.returnFlight(ExcavationClodHurler.this, owner, impact, item, ticks);
    }

    @Override
    public void returnFx(PlayerRef owner) {
      BlockFling.returnFx(ExcavationClodHurler.this, owner);
    }
  });

  /** A dig that found a target, waiting for the block's drops. */
  private record Aim(BlockRef block, BlockStateRef state, LivingRef target, double damage, long tick) {
  }

  /** What a flung clod is made of and its flight, shared by every leg of a bounced clod. */
  private record Clod(Id block, BlockStateRef state, ItemRef look, ExcavationClods.Flight flight) {
  }

  private record Yield(BlockRef block, long tick, Consumer<Return> takeOver) {
  }

  /** Offered every natural shovel dig Clod Hurler would act on, and every clod it launches from one. */
  public interface ThrowHook {
    /**
     * True takes the dig over: Clod Hurler throws nothing for it and the dug block drops once through the normal
     * path. {@code target} is the hostile Clod Hurler would have thrown at, or null when none is in range.
     */
    default boolean claim(PlayerRef owner, BlockRef dug, @Nullable LivingRef target) {
      return false;
    }

    /** Runs on the owner's thread right after a dug block left as a clod. */
    default void thrown(PlayerRef owner, EntityRef clod) {
    }
  }

  @FunctionalInterface
  public interface LaunchListener {
    /** Runs on the owner's thread right after the block dug at {@code source} left as a clod toward {@code target}. */
    void launched(PlayerRef owner, EntityRef clod, BlockRef source, @Nullable LivingRef target);
  }

  /** A dug block's drops handed to the ability that yielded it, to bring back once with {@link #land}. */
  public static final class Return {
    private final PlayerRef owner;
    private final List<ItemRef> items;
    private final Loc from;
    private boolean landed;

    Return(PlayerRef owner, List<ItemRef> items, Loc from) {
      this.owner = owner;
      this.items = List.copyOf(items);
      this.from = from;
    }

    public List<ItemRef> items() {
      List<ItemRef> copies = new ArrayList<>(items.size());
      for (ItemRef item : items) {
        copies.add(item.copy());
      }
      return copies;
    }

    /** Where the block was dug. */
    public Loc from() {
      return from;
    }

    /**
     * Brings the drops back from {@code impact} into the owner's inventory, flying there where sprites are drawn, with
     * what does not fit at their feet; on the ground at {@code impact} when the owner is offline. Only the first call
     * does anything.
     */
    public synchronized void land(Loc impact) {
      if (landed) {
        return;
      }
      landed = true;
      for (ItemRef item : items) {
        if (!owner.isOnline()) {
          impact.world().dropItemNaturally(impact.position(), item);
        } else if (!ExcavationFidelity.pocket(owner, item, impact, null)) {
          for (ItemRef left : owner.inventory().addItem(item.copy())) {
            owner.world().dropItemNaturally(owner.location().position(), left);
          }
        }
      }
    }
  }

  /** Hears every dig Clod Hurler acts on and every clod it launches until the subscription is cancelled. */
  public static Subscription onThrow(ThrowHook hook) {
    Object key = new Object();
    THROW_HOOKS.put(key, hook);
    return () -> THROW_HOOKS.remove(key, hook);
  }

  /** Hears every clod launched from a dug block until the subscription is cancelled. */
  public static Subscription onLaunch(LaunchListener listener) {
    Object key = new Object();
    LAUNCH_LISTENERS.put(key, listener);
    return () -> LAUNCH_LISTENERS.remove(key, listener);
  }

  /**
   * Extra hostiles, after the first, that a dig's clod is copied toward: each copy is a display of the dug block that
   * hits like the clod and drops nothing. Contributions add up; a second call for {@code source} replaces the first.
   */
  public static void contributeTargets(Id source, ToIntFunction<PlayerRef> extra) {
    EXTRA_TARGETS.put(source, extra);
  }

  /**
   * Claims the block {@code player} is digging this tick: Clod Hurler throws nothing for it, and its drops go to
   * {@code takeOver} instead of the ground, to be brought back once through {@link Return#land}. Call it from a
   * block break handler that runs before {@link EventPriority#MONITOR}.
   */
  public static void yield(PlayerRef player, BlockRef dug, Consumer<Return> takeOver) {
    YIELDS.put(player.uuid(), new Yield(dug, player.ticksLived(), takeOver));
  }

  static int extraTargets(PlayerRef player) {
    int total = 0;
    for (ToIntFunction<PlayerRef> extra : EXTRA_TARGETS.values()) {
      total += Math.max(0, extra.applyAsInt(player));
    }
    return total;
  }

  public ExcavationClodHurler() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("coarse_dirt"));
    setInterval(4410);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("coarse_dirt"))
        .key("challenge_excavation_clod_hurler_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_excavation_clod_hurler_500", "excavation.clod-hurler.hits", 500, 600);
  }

  @Override
  protected void onRuntimeActivated() {
    throwing.activate();
  }

  @Override
  public void unregister() {
    throwing.close();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TRIGGER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    double f = getLevelPercent(level);
    statLore(v, TextFormat.RED, "x ", Format.f(damageMultiplier(f), 2), 1);
    statLore(v, TextFormat.GREEN, "+ ", Format.f(range(f), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.block();
    Yield yielded = YIELDS.get(p.uuid());
    if (yielded != null && yielded.tick() == p.ticksLived() && sameBlock(yielded.block(), block)) {
      aims.remove(p.uuid());
      return;
    }
    if (BonusBreaks.isActive(p) || ShovelInHand.resolve(p) == null || !ExcavationBlocks.isShovelable(block.type())
        || XpProvenance.isPlayerPlaced(block) || !preference(p, TRIGGER).allows(p.isSneaking())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    double f = getLevelPercent(level);
    Vec3 from = block.center().position();
    LivingRef target = nearestQuarry(p, from, range(f), Set.of());
    for (ThrowHook hook : THROW_HOOKS.values()) {
      if (hook.claim(p, block, target)) {
        return;
      }
    }
    if (target == null) {
      return;
    }
    ItemRef shovel = ShovelInHand.resolve(p);
    double damage = damage(heldDamage(p, shovel), heft(block.type()),
        from.distance(BlockFling.aimPoint(target, 0)), f, getConfig());
    aims.put(p.uuid(), new Aim(block, block.state(), target, damage, p.ticksLived()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    Yield yielded = YIELDS.remove(p.uuid());
    if (yielded != null && yielded.tick() == p.ticksLived() && sameBlock(yielded.block(), e.block())) {
      aims.remove(p.uuid());
      handOver(p, e, yielded);
      return;
    }
    Aim aim = aims.remove(p.uuid());
    if (aim == null || aim.tick() != p.ticksLived() || !sameBlock(aim.block(), e.block()) || e.items().size() != 1) {
      return;
    }
    LivingRef target = aim.target();
    if (!target.isValid() || target.isDead() || !target.world().equals(p.world())) {
      return;
    }
    ItemEntityRef drop = e.items().get(0);
    ItemRef carried = drop.item().copy();
    if (carried.isEmpty()) {
      return;
    }
    Loc spawn = e.block().center().add(0D, 0.4D, 0D);
    double distance = spawn.position().distance(BlockFling.aimPoint(target, 0));
    int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
    Vec3 velocity = BlockFling.launch(spawn.position(), BlockFling.aimPoint(target, ticks), ticks);
    Thrown real = throwReal(p, aim, spawn, velocity, carried, ticks);
    if (real != null) {
      e.items().remove(drop);
      addStat(p, "excavation.clod-hurler.thrown", 1);
      EntityRef clod = real.entity();
      if (clod != null) {
        launched(p, clod, e.block(), target);
      }
      copies(p, aim, spawn, carried);
      return;
    }
    Clod clod = new Clod(carried.type(), aim.state(), lookOf(aim.state(), carried),
        new ExcavationClods.Flight(aim.damage()));
    EntityRef[] launching = new EntityRef[1];
    LAUNCHING.set(launching);
    boolean flung;
    try {
      flung = fling(p, spawn, velocity, ticks, carried, true, clod);
    } finally {
      LAUNCHING.remove();
    }
    if (!flung) {
      return;
    }
    e.items().remove(drop);
    addStat(p, "excavation.clod-hurler.thrown", 1);
    if (launching[0] != null) {
      launched(p, launching[0], e.block(), target);
    }
    copies(p, aim, spawn, carried);
  }

  private static void launched(PlayerRef p, EntityRef clod, BlockRef source, LivingRef target) {
    for (ThrowHook hook : THROW_HOOKS.values()) {
      hook.thrown(p, clod);
    }
    for (LaunchListener listener : LAUNCH_LISTENERS.values()) {
      listener.launched(p, clod, source, target);
    }
  }

  /** Display copies of a dig's clod toward the next nearest hostiles, as many as the contributed extra targets. */
  private void copies(PlayerRef p, Aim aim, Loc spawn, ItemRef carried) {
    int extra = extraTargets(p);
    if (extra <= 0) {
      return;
    }
    Set<UUID> taken = new HashSet<>();
    taken.add(aim.target().uuid());
    double range = range(getLevelPercent(getActiveLevel(p)));
    for (int i = 0; i < extra; i++) {
      LivingRef next = nearestQuarry(p, spawn.position(), range, taken);
      if (next == null) {
        return;
      }
      taken.add(next.uuid());
      double distance = spawn.position().distance(BlockFling.aimPoint(next, 0));
      int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
      Vec3 velocity = BlockFling.launch(spawn.position(), BlockFling.aimPoint(next, ticks), ticks);
      ItemRef look = lookOf(aim.state(), carried);
      Clod copy = new Clod(carried.type(), aim.state(), look, new ExcavationClods.Flight(aim.damage()));
      fling(p, spawn, velocity, ticks, look.copy(), false, copy);
    }
  }

  private void handOver(PlayerRef p, BlockDropItemEvent e, Yield yielded) {
    List<ItemRef> items = new ArrayList<>();
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item().copy();
      if (!item.isEmpty()) {
        items.add(item);
      }
    }
    e.items().clear();
    Return handed = new Return(p, items, e.block().center());
    try {
      yielded.takeOver().accept(handed);
    } catch (RuntimeException error) {
      handed.land(handed.from());
      throw error;
    }
  }

  /** Throws the dug block as a registered thrown block; null where thrown entities are unavailable. */
  private @Nullable Thrown throwReal(PlayerRef p, Aim aim, Loc spawn, Vec3 velocity, ItemRef carried, int ticks) {
    ThrownPort port = ThrownPort.current();
    if (!port.available()) {
      return null;
    }
    Id block = carried.type();
    ExcavationClods.Flight flight = new ExcavationClods.Flight(aim.damage());
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(14D / heft(block))
        .lifetimeTicks(ticks + getConfig().flightGraceTicks)
        .onHit((ThrownHit hit) -> landed(p, hit, aim, carried, flight))
        .keeps(carried)
        .build();
    return port.throwBlock(p, aim.state(), spawn, velocity, spec).orElse(null);
  }

  private void landed(PlayerRef owner, ThrownHit hit, Aim aim, ItemRef carried, ExcavationClods.Flight flight) {
    Loc impact = hit.at();
    Thrown flying = hit.thrown();
    flight.course((EntityRef next) -> flying.active() && flying.redirect(next));
    if (hit.entity() instanceof LivingRef target) {
      strike(owner, target, carried.type(), impact, flight);
    }
    ExcavationFidelity.cue(this, impact, "clod_impact", FxArgs.builder().id("block", carried.type()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter ignored) -> BlockFling.impactFx(this, owner, impact, aim.state()));
    if (flight.takeRedirect()) {
      return;
    }
    hit.thrown().remove();
    if (owner.isOnline()) {
      ExcavationFinds.surface(owner, impact, carried, null);
    } else {
      impact.world().dropItemNaturally(impact.position(), carried);
    }
  }

  /**
   * Flings a clod where thrown blocks are unavailable. Its hits land through {@link #strike} like a thrown block's, and
   * a bounce flings a second leg from above the mob it hit; only the first leg carries {@code carried}.
   */
  private boolean fling(PlayerRef p, Loc spawn, Vec3 velocity, int ticks, ItemRef carried, boolean keeps, Clod clod) {
    AxeThrow.Fling fling = new AxeThrow.Fling(carried, clod.state(), clod.look(), velocity, clod.flight().damage(),
        keeps, keeps, ticks + getConfig().flightGraceTicks, (PlayerRef owner, LivingRef target, Loc impact) -> {
          clod.flight().course((EntityRef next) -> next instanceof LivingRef living && bounce(owner, target, living, clod));
          strike(owner, target, clod.block(), impact, clod.flight());
        });
    return throwing.fling(p, spawn, fling, getConfig().maxInFlight);
  }

  private boolean bounce(PlayerRef owner, LivingRef from, LivingRef next, Clod clod) {
    Loc spawn = from.location().add(0D, from.height() + 0.3D, 0D);
    double distance = spawn.position().distance(BlockFling.aimPoint(next, 0));
    int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
    Vec3 velocity = BlockFling.launch(spawn.position(), BlockFling.aimPoint(next, ticks), ticks);
    return fling(owner, spawn, velocity, ticks, clod.look().copy(), false, clod);
  }

  /** One clod landing on a mob, however it flew: the routes hear it, then it deals its damage and may bounce on. */
  private void strike(PlayerRef owner, LivingRef target, Id block, Loc impact, ExcavationClods.Flight flight) {
    if (!isQuarry(target) || !owner.isOnline()) {
      return;
    }
    ExcavationClods.publish(new ExcavationClods.Strike(owner, target, block, impact, flight));
    double dealt = flight.damage();
    AbilityDamage.deal(target, dealt, owner);
    if (!flight.unpaid()) {
      addStat(owner, "excavation.clod-hurler.hits", 1);
      if (MobOrigin.paysKillReward(getSkill(), owner, target)) {
        xp(owner, target.location(), getConfig().xpPerHit, "excavation:clod-hurler");
      }
    }
    BlockFling.hitFx(this, owner, target);
    if (masterworked(owner)) {
      LivingRef next = nearestQuarry(owner, target.location().position(), getConfig().masterworkBounceRange,
          Set.of(target.uuid()));
      if (next != null) {
        flight.bounceUnpaid(next, dealt * getConfig().masterworkBounceShare);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    throwing.projectileHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    throwing.entityRemoved(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    throwing.entityDamaged(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    throwing.entityDied(e);
  }

  @Handle
  public void on(ChunkEntitiesEvent e) {
    if (e.phase() == ChunkEntitiesEvent.Phase.LOAD) {
      throwing.sweep(e.entities());
    }
  }

  @Handle
  public void on(PlayerJoinEvent event) {
    throwing.joined(event.player());
  }

  @Handle
  public void on(PlayerQuitEvent event) {
    aims.remove(event.player().uuid());
    YIELDS.remove(event.player().uuid());
    throwing.quit(event.player());
  }

  /**
   * Earthshaper: throws a dirt clod made from nothing at {@code target}. It hits like a dug dirt block and is spent
   * wherever it lands, so it never becomes an item.
   */
  void hurlConjuredDirt(PlayerRef p, LivingRef target) {
    int level = getActiveLevel(p);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(DIRT);
    if (level <= 0 || state == null || !p.isOnline() || !isQuarry(target) || !target.world().equals(p.world())) {
      return;
    }
    ItemRef dirt = AdaptApi.platform().host().items().create(DIRT);
    Loc spawn = p.eyeLocation();
    double distance = spawn.position().distance(BlockFling.aimPoint(target, 0));
    int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
    Vec3 velocity = BlockFling.launch(spawn.position(), BlockFling.aimPoint(target, ticks), ticks);
    double damage = damage(heldDamage(p, p.inventory().mainHand()), heft(DIRT), distance, getLevelPercent(level),
        getConfig());
    fling(p, spawn, velocity, ticks, dirt, false, new Clod(DIRT, state, lookOf(state, dirt),
        new ExcavationClods.Flight(damage)));
  }

  /**
   * A conjured dirt clod on Clod Hurler's arc from {@code from} toward {@code target}: it carries no block and drops
   * nothing, deals {@code damage} on a hit and then runs {@code onImpact}. False when the target is not a hostile in
   * the player's world or the throw cap is full.
   */
  public boolean fling(PlayerRef p, Loc from, LivingRef target, double damage, Consumer<LivingRef> onImpact) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(DIRT);
    if (state == null || !p.isOnline() || !isQuarry(target) || !target.world().equals(p.world())) {
      return false;
    }
    ItemRef dirt = AdaptApi.platform().host().items().create(DIRT);
    double distance = from.position().distance(BlockFling.aimPoint(target, 0));
    int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
    Vec3 velocity = BlockFling.launch(from.position(), BlockFling.aimPoint(target, ticks), ticks);
    AxeThrow.Fling fling = new AxeThrow.Fling(dirt, state, lookOf(state, dirt), velocity, damage, false, false,
        ticks + getConfig().flightGraceTicks, (PlayerRef owner, LivingRef hit, Loc impact) -> {
          if (!isQuarry(hit) || !owner.isOnline()) {
            return;
          }
          AbilityDamage.deal(hit, damage, owner);
          BlockFling.hitFx(this, owner, hit);
          onImpact.accept(hit);
        });
    return throwing.fling(p, from, fling, getConfig().maxInFlight);
  }

  private @Nullable LivingRef nearestQuarry(PlayerRef p, Vec3 from, double range, Set<UUID> except) {
    Box box = new Box(from.x() - range, from.y() - range, from.z() - range, from.x() + range, from.y() + range,
        from.z() + range);
    LivingRef nearest = null;
    double best = range * range;
    for (EntityRef entity : p.world().entitiesIn(box, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (except.contains(living.uuid())) {
        continue;
      }
      double distance = living.location().position().distanceSquared(from);
      if (distance <= best && isQuarry(living) && p.hasLineOfSight(living) && canDamageTarget(p, living)) {
        nearest = living;
        best = distance;
      }
    }
    return nearest;
  }

  /** A hostile mob nobody tamed: never a player, a pet, or a mob that only fights back. */
  static boolean isQuarry(LivingRef target) {
    return target.isValid() && !target.isDead() && !(target instanceof PlayerRef) && target.has(EntityTrait.ENEMY)
        && AdaptationDamageTargets.allows(target, true) && target.tameOwner() == null;
  }

  private static boolean sameBlock(BlockRef a, BlockRef b) {
    return a.x() == b.x() && a.y() == b.y() && a.z() == b.z() && a.world().equals(b.world());
  }

  private static ItemRef lookOf(BlockStateRef state, ItemRef carried) {
    Id placed = state.placementItem();
    return placed == null || placed.path().equals("air") ? carried.copyWithAmount(1)
        : AdaptApi.platform().host().items().create(placed);
  }

  /**
   * Attack damage of the shovel in hand: the player's live attack damage, which carries the held item's own modifiers
   * and so covers shovels from other mods, plus Sharpness. Falls back to the vanilla table when the platform reports
   * no more than a bare hand.
   */
  static double heldDamage(PlayerRef p, ItemRef shovel) {
    int sharpness = shovel.enchantmentLevel(ENCHANT_SHARPNESS);
    double live = p.hasAttribute(Attributes.ATTACK_DAMAGE) ? p.attributeValue(Attributes.ATTACK_DAMAGE) : Double.NaN;
    if (Double.isNaN(live) || live <= 1D) {
      return shovelDamage(shovel.type(), sharpness);
    }
    return live + sharpnessBonus(sharpness);
  }

  /** Vanilla attack damage of a shovel type plus Java Sharpness ({@code 0.5 * level + 0.5}). */
  static double shovelDamage(Id shovel, int sharpness) {
    double base = switch (shovel.isMinecraft() ? shovel.path() : "") {
      case "netherite_shovel" -> 6.5D;
      case "diamond_shovel" -> 5.5D;
      case "iron_shovel" -> 4.5D;
      case "stone_shovel", "copper_shovel" -> 3.5D;
      default -> 2.5D;
    };
    return base + sharpnessBonus(sharpness);
  }

  private static double sharpnessBonus(int sharpness) {
    return sharpness > 0 ? (0.5D * sharpness) + 0.5D : 0D;
  }

  /** How hard a dug block hits: snow and sand soft, dirt middling, gravel and clay heavy. */
  static double heft(Id block) {
    return block.isMinecraft() ? HEFT.getOrDefault(block.path(), 0.8D) : 0.8D;
  }

  /** Damage rises from {@code closeFactor} at point blank to full at the sweet spot, then holds. */
  static double distanceFactor(double distance, Config config) {
    double reach = Math.max(0D, Math.min(1D, distance / Math.max(0.1D, config.sweetSpotBlocks)));
    return config.closeFactor + ((1D - config.closeFactor) * reach);
  }

  static double damage(double shovel, double heft, double distance, double levelPercent, Config config) {
    double raw = shovel * heft * distanceFactor(distance, config)
        * (config.damageMultiplierBase + (levelPercent * config.damageMultiplierFactor));
    return Math.min(config.maxDamage, raw);
  }

  public double damageMultiplier(double levelPercent) {
    return getConfig().damageMultiplierBase + (levelPercent * getConfig().damageMultiplierFactor);
  }

  double range(double levelPercent) {
    return getConfig().rangeBase + (levelPercent * getConfig().rangeFactor);
  }

  @ConfigDescription("Digging soft ground with a shovel flings the dug block at the nearest hostile mob in sight; its drop flies back to you.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Throw range in blocks at level 1 before level scaling.", impact = "Higher values let digs reach farther mobs.")
    double rangeBase = 7;
    @ConfigDoc(value = "Range in blocks added at maximum level.", impact = "Higher values grow the range faster with level.")
    double rangeFactor = 25;
    @ConfigDoc(value = "Damage multiplier at level 0, applied to the held shovel's attack damage times block heft.", impact = "Higher values make every throw hit harder.")
    double damageMultiplierBase = 0.8;
    @ConfigDoc(value = "Damage multiplier added at maximum level.", impact = "Higher values reward leveling with stronger throws.")
    double damageMultiplierFactor = 0.6;
    @ConfigDoc(value = "Highest damage one throw can deal.", impact = "Lower values cap enchanted netherite shovels sooner.")
    double maxDamage = 14;
    @ConfigDoc(value = "Flight distance in blocks at which a throw reaches full damage.", impact = "Higher values ask for longer shots before damage peaks.")
    double sweetSpotBlocks = 8;
    @ConfigDoc(value = "Share of full damage a point-blank throw deals.", impact = "Higher values make close throws closer to full damage.")
    double closeFactor = 0.6;
    @ConfigDoc(value = "Blocks per tick a flung block travels, before its arc.", impact = "Higher values give flatter, faster throws.")
    double throwSpeed = 1.1;
    @ConfigDoc(value = "Ticks a flung block may fly past its planned arc before it returns on its own.", impact = "Higher values let missed throws fall farther before they come back.")
    int flightGraceTicks = 20;
    @ConfigDoc(value = "Ticks a block's drop takes to fly back to you after landing.", impact = "Higher values show a slower return.")
    int returnTicks = 7;
    @ConfigDoc(value = "Most flung blocks in the air on the server at once.", impact = "Lower values cap the server cost of many diggers fighting at once.")
    int maxInFlight = 64;
    @ConfigDoc(value = "XP for each throw that hits a natural mob.", impact = "Higher values speed up Excavation from fighting with thrown blocks.")
    double xpPerHit = 4;
    @ConfigDoc(value = "Blocks around a hit mob a masterworked clod looks for another hostile to bounce onto.", impact = "Higher values bounce farther.")
    double masterworkBounceRange = 6;
    @ConfigDoc(value = "Share of the clod's damage its masterworked bounce deals to the second mob.", impact = "Higher values make the bounce hit harder.")
    double masterworkBounceShare = 0.5;

    public Config() {
      baseCost = 3;
      initialCost = 2;
      costFactor = 0.6;
      maxLevel = 5;
    }
  }
}
