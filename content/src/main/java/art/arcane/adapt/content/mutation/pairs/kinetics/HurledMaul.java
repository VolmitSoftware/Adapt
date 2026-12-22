package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.inventory.InventoryPickupItemEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Axes, first ability: throw the mace like a war axe. It arcs out, comes down as a smash from the
 * height of its arc and flies back. The real mace never leaves the inventory; its slot holds it under a lock
 * ({@link MaulLock}) while a display copy flies.
 */
public final class HurledMaul extends PairAbility<HurledMaul.Config> {
  static final Id CUE = Id.adapt("kinetics/hurled_maul");
  private static final Id WHISTLE = Id.minecraft("item.trident.throw");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  private static final Id WHOOSH = Id.minecraft("entity.breeze.whirl");
  private static final double HAND_OFFSET = 0.5D;
  private static final double SUBSTEP = 0.5D;
  /** Feet to the far corner of a tall body, so the body search around a point finds every creature it could touch. */
  private static final double BODY_REACH = 3D;
  private final Map<UUID, Flight> flights = playerState();
  private final MaulLock lock = new MaulLock(this::live);

  public HurledMaul(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("heavy_core"), Id.minecraft("obsidian")));
  }

  @Override
  public void unregister() {
    for (Flight flight : List.copyOf(flights.values())) {
      finish(flight, false);
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 3);
  }

  /** Whether {@code throwId} names a mace in flight right now. */
  boolean live(String throwId) {
    for (Flight flight : flights.values()) {
      if (flight.id.equals(throwId)) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || BlockClicks.opensBlock(e)
        || !ItemKinds.isMace(e.item()) || lock.locked(e.item()) || flights.containsKey(p.uuid())
        || (p.isOnGround() && !p.isSprinting()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  /** A locked slot never swings or uses the mace it holds. */
  @Handle(priority = EventPriority.LOWEST)
  public void onLockedUse(PlayerInteractEvent e) {
    if (lock.locked(e.item())) {
      e.setUseItem(UseResult.DENY);
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PrePlayerAttackEntityEvent e) {
    if (lock.locked(e.player().inventory().mainHand())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && e.cause() == DamageCause.ENTITY_ATTACK && !AbilityDamage.dealing()
        && lock.locked(p.inventory().mainHand())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(InventoryClickEvent e) {
    PlayerRef p = e.player();
    ItemRef button = e.hotbarButton() >= 0 ? p.inventory().item(e.hotbarButton()) : null;
    if (lock.locked(e.currentItem()) || lock.locked(e.cursor()) || lock.locked(button)) {
      e.setCancelled(true);
      return;
    }
    if (lock.dead(e.currentItem())) {
      e.setCurrentItem(MaulLock.strip(e.currentItem()));
    }
    if (lock.dead(e.cursor())) {
      e.setCursor(MaulLock.strip(e.cursor()));
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerDropItemEvent e) {
    if (lock.locked(e.itemDrop().item())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerSwapHandItemsEvent e) {
    if (lock.locked(e.mainHand()) || lock.locked(e.offHand())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    lock.stripAll(e.player());
    lock.stripDead(e.inventory());
  }

  /** A tagged mace never moves between containers; dead tags come off so the next move carries a plain mace. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(InventoryMoveItemEvent e) {
    if (MaulLock.tagged(e.item())) {
      e.setCancelled(true);
      lock.stripDead(e.source());
      lock.stripDead(e.destination());
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(InventoryPickupItemEvent e) {
    if (MaulLock.tagged(e.item().item())) {
      e.item().setItem(MaulLock.strip(e.item().item()));
    }
  }

  /** A live mace that leaves its slot ends the throw; a dead tag that lands in a slot comes off. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    PlayerRef p = e.player();
    Flight flight = flights.get(p.uuid());
    String left = MaulLock.id(e.oldItem());
    if (flight != null && flight.id.equals(left) && !flight.id.equals(MaulLock.id(e.newItem()))) {
      finish(flight, false);
    }
    if (lock.dead(e.newItem()) && e.slot() >= 0 && e.slot() < p.inventory().size()) {
      p.inventory().setItem(e.slot(), MaulLock.strip(e.newItem()));
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerDeathEvent e) {
    Flight flight = flights.get(e.player().uuid());
    if (flight != null) {
      finish(flight, false);
    }
    List<ItemRef> drops = e.drops();
    for (int i = 0; i < drops.size(); i++) {
      if (MaulLock.tagged(drops.get(i))) {
        drops.set(i, MaulLock.strip(drops.get(i)));
      }
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    Flight flight = flights.get(e.player().uuid());
    if (flight != null) {
      finish(flight, false);
    }
    lock.stripAll(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    lock.stripAll(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    int slot = p.inventory().heldSlot();
    ItemRef mace = p.inventory().item(slot);
    Vec3 aim = p.eyeLocation().direction();
    if (!ItemKinds.isMace(mace) || aim.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    String id = UUID.randomUUID().toString();
    ItemRef flown = MaulLock.strip(mace);
    Loc from = p.eyeLocation().add(aim.normalize().multiply(HAND_OFFSET));
    Vec3 velocity = aim.normalize().multiply(launchSpeed(byLevel(c.rangeByLevel, level), c.gravity));
    Flight flight = new Flight(id, p, flown, from, velocity, level);
    flights.put(p.uuid(), flight);
    p.inventory().setItem(slot, MaulLock.lock(mace, id));
    flight.display = ThrownPort.current().throwItem(p, flown, from, velocity,
        ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(c.spin).gravity(c.gravity).drag(0D).pierce(Integer.MAX_VALUE)
            .lifetimeTicks(c.maxFlightTicks + c.returnTicks).build()).orElse(null);
    flight.task = AdaptApi.scheduler().repeatEntity(p, () -> step(flight), 1L, 1L, () -> finish(flight, false));
    cue(from, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).vector("direction", velocity).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(flown), 4, 0D, 0D, 0D, 0.1D, 0.05D)
            .sound(WHISTLE, 0.8F, 0.6F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Launch speed whose 45 degree arc on flat ground carries {@code range} blocks under {@code gravity}. */
  static double launchSpeed(double range, double gravity) {
    return Math.sqrt(Math.max(0D, range) * gravity);
  }

  /** The counted drop of a smash: from the arc's top to the impact, at most {@code cap}. */
  static double countedDrop(double apexY, double impactY, double cap) {
    return Math.min(cap, Math.max(0D, apexY - impactY));
  }

  private void step(Flight flight) {
    if (flight.landed) {
      return;
    }
    PlayerRef p = flight.owner;
    Config c = getConfig();
    if (!p.isOnline() || !flight.at.sameWorld(p.location()) || ++flight.ticks > c.maxFlightTicks) {
      finish(flight, true);
      return;
    }
    double range = byLevel(c.rangeByLevel, flight.level);
    for (double part = SUBSTEP; part <= 1D + 1.0E-9D; part += SUBSTEP) {
      Loc next = flight.at.add(flight.velocity.multiply(SUBSTEP));
      if (flight.at.world().blockAt(next).isSolid()) {
        land(flight);
        return;
      }
      flight.at = next;
      flight.apex = Math.max(flight.apex, next.y());
      if (bodyAt(p, next, c.hitRadius)) {
        land(flight);
        return;
      }
    }
    Vec3 flat = flight.at.position().subtract(flight.from.position()).withY(0D);
    if (flat.lengthSquared() >= range * range) {
      flight.velocity = new Vec3(0D, flight.velocity.y(), 0D);
    }
    flight.velocity = flight.velocity.add(0D, -c.gravity, 0D);
  }

  /** The mace comes down: every creature in the radius takes a smash from the arc's drop, then it flies home. */
  private void land(Flight flight) {
    flight.landed = true;
    cancel(flight);
    PlayerRef p = flight.owner;
    Config c = getConfig();
    Loc at = flight.at;
    double drop = countedDrop(flight.apex, at.y(), byLevel(c.dropCapByLevel, flight.level));
    double radius = byLevel(c.radiusByLevel, flight.level);
    double share = byLevel(c.shareByLevel, flight.level);
    List<LivingRef> struck = KineticsKit.foes(this, p, at, radius, KineticsKit.MAX_CREATURES);
    for (LivingRef foe : struck) {
      if (!TargetRules.harmable(this, p, foe)) {
        continue;
      }
      double damage = MaceSmash.damageFor(flight.mace, drop, foe) * share * (foe instanceof PlayerRef ? c.playerShare : 1D);
      Vec3 away = foe.location().position().subtract(at.position()).withY(0D);
      Vec3 push = (away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(c.knockback)).add(0D, c.lift, 0D);
      boolean movable = foe instanceof PlayerRef || TargetRules.movable(p, foe);
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (!foe.isValid() || foe.isDead()) {
          return;
        }
        AbilityDamage.deal(foe, damage, p);
        if (movable) {
          foe.setVelocity(foe.velocity().add(push));
        }
      });
    }
    BlockRef floor = floor(at);
    cue(at, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).number("radius", radius)
            .id("block", floor.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .ring(Particles.blockCrack(floor.state()), radius, 16, 0.1D)
            .dustRing(SkillMaterial.KINETICS_IMPACT, radius * 0.5D, 10, 0.8F)
            .sound(SMASH_HEAVY, 1F, 0.9F));
    if (flight.display != null && flight.display.active()) {
      flight.display.recall();
    }
    AdaptApi.scheduler().runEntity(p, () -> finish(flight, true), c.returnTicks);
  }

  /** Whether a creature the player may hurt has its body within {@code reach} of {@code at}. */
  private boolean bodyAt(PlayerRef p, Loc at, double reach) {
    for (LivingRef foe : KineticsKit.foes(this, p, at, reach + BODY_REACH, KineticsKit.MAX_CREATURES)) {
      double distance = KineticsKit.distanceToBounds(at, foe.boundingBox());
      if (Double.isFinite(distance) && distance <= reach) {
        return true;
      }
    }
    return false;
  }

  private static BlockRef floor(Loc at) {
    BlockRef here = at.world().blockAt(at);
    return here.isSolid() ? here : at.world().blockAt(at.add(0D, -1D, 0D));
  }

  /** Ends a throw: the slot's lock comes off and the display is gone; {@code home} draws the mace's return. */
  private void finish(Flight flight, boolean home) {
    flight.landed = true;
    cancel(flight);
    if (flight.display != null && flight.display.active()) {
      flight.display.remove();
    }
    if (!flights.remove(flight.owner.uuid(), flight) && flight.finished) {
      return;
    }
    flight.finished = true;
    PlayerRef p = flight.owner;
    if (!p.isOnline()) {
      return;
    }
    lock.stripAll(p);
    if (home) {
      Vec3 back = flight.at.position().subtract(p.location().position());
      cue(p.location().add(0D, 1D, 0D), new FxCue(CUE, KineticsKit.args(this).integer("phase", 2).vector("direction", back).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
              .particle(Particles.GUST, 1, 0D, 0D, 0D, 0.1D, 0D)
              .sound(WHOOSH, 0.6F, 1.2F));
    }
  }

  private static void cancel(Flight flight) {
    TaskHandle task = flight.task;
    if (task != null) {
      flight.task = null;
      task.cancel();
    }
  }

  /** One mace in flight: where it is, how it moves, the top of its arc and the throw's lock id. */
  private static final class Flight {
    private final String id;
    private final PlayerRef owner;
    private final ItemRef mace;
    private final Loc from;
    private final int level;
    private Loc at;
    private Vec3 velocity;
    private double apex;
    private int ticks;
    private boolean landed;
    private boolean finished;
    private @Nullable TaskHandle task;
    private @Nullable Thrown display;

    private Flight(String id, PlayerRef owner, ItemRef mace, Loc from, Vec3 velocity, int level) {
      this.id = id;
      this.owner = owner;
      this.mace = mace;
      this.from = from;
      this.level = level;
      this.at = from;
      this.velocity = velocity;
      this.apex = from.y();
    }
  }

  @ConfigDescription("Use your mace while airborne or sprinting to throw it. It smashes where it lands, as hard as its arc, and returns to your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the throw carries on flat ground at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther targets.")
    double[] rangeByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Reach of the smash where the mace lands at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a crowd.")
    double[] radiusByLevel = {3D, 3.5D, 4D};
    @ConfigDoc(value = "Share of a full smash each creature takes at levels 1, 2 and 3.", impact = "Higher values make the impact hit harder.")
    double[] shareByLevel = {0.7D, 0.85D, 1.0D};
    @ConfigDoc(value = "Most drop the smash counts at levels 1, 2 and 3, from the top of the arc to the impact, in blocks.", impact = "Higher values let high arcs and drops hit harder.")
    double[] dropCapByLevel = {8D, 9D, 10D};
    @ConfigDoc(value = "Share of the impact a player takes.", impact = "Higher values make the throw stronger in PvP.")
    double playerShare = 0.6D;
    @ConfigDoc(value = "Gravity on the flying mace, in blocks per tick per tick.", impact = "Higher values make the arc steeper and the flight faster.")
    double gravity = 0.05D;
    @ConfigDoc(value = "How close a creature must come to the flying mace to stop it, in blocks.", impact = "Higher values make the mace easier to land on a body.")
    double hitRadius = 0.8D;
    @ConfigDoc(value = "Most ticks the mace flies before it gives up and comes home.", impact = "Higher values allow longer drops.")
    int maxFlightTicks = 100;
    @ConfigDoc(value = "Ticks the mace takes to fly back to your hand after it lands.", impact = "Higher values keep your slot locked longer.")
    int returnTicks = 20;
    @ConfigDoc(value = "Spin of the flying mace, in degrees per tick.", impact = "Higher values spin it faster.")
    double spin = 30D;
    @ConfigDoc(value = "Outward push on each creature struck, in blocks per tick.", impact = "Higher values throw the crowd farther.")
    double knockback = 0.6D;
    @ConfigDoc(value = "Upward push on each creature struck, in blocks per tick.", impact = "Higher values throw the crowd higher.")
    double lift = 0.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
