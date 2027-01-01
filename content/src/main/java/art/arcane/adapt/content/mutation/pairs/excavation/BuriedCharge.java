package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHeave;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Excavation leading Crafting, third ability: a sneak-right-click with a shovel on natural soft ground buries a charge
 * pressed from sixteen Spoil Satchel spoil. The first hostile mob to step on the cell sets it off after a quarter
 * second: the ground bursts up, throws the mobs on it into the air, slows them, and sets off any other of the owner's
 * charges inside the burst. The cell keeps its own block throughout, so a crash or a break leaves nothing to restore.
 */
public final class BuriedCharge extends PairAbility<BuriedCharge.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id GRAVEL_PLACE = Id.minecraft("block.gravel.place");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("dirt"), Id.minecraft("grass_block"), Id.minecraft("coarse_dirt"),
      Id.minecraft("podzol"), Id.minecraft("rooted_dirt"), Id.minecraft("mycelium"), Id.minecraft("sand"),
      Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay"), Id.minecraft("mud"));
  private final Map<UUID, List<Charge>> armed = new ConcurrentHashMap<>();

  public BuriedCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxArmedByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  /** One buried charge: where it sits, whose it is, and what it was pressed at. */
  private static final class Charge {
    private final UUID owner;
    private final WorldRef world;
    private final int x;
    private final int y;
    private final int z;
    private final Id block;
    private final int level;
    private final long expires;
    private final AtomicReference<TaskHandle> task = new AtomicReference<>();
    private volatile boolean sprung;
    private volatile int wait = -1;
    private int age;

    Charge(UUID owner, BlockRef cell, int level, long expires) {
      this.owner = owner;
      this.world = cell.world();
      this.x = cell.x();
      this.y = cell.y();
      this.z = cell.z();
      this.block = cell.type();
      this.level = level;
      this.expires = expires;
    }

    BlockRef cell() {
      return world.blockAt(x, y, z);
    }

    Loc center() {
      return new Loc(world, x + 0.5D, y + 0.5D, z + 0.5D);
    }
  }

  // --------------------------------------------------------------------- arm

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef cell = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || cell == null
        || !player.isSneaking() || getActiveLevel(player) <= 0 || !ItemKinds.isShovel(player.inventory().mainHand())
        || !SOFT.contains(cell.type()) || XpProvenance.isPlayerPlaced(cell)
        || SpoilStore.total(player) < getConfig().spoilPerCharge) {
      return;
    }
    fire(player, null, cell.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef cell = e.clickedBlock();
    List<Charge> mine = armed.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
    int level = use.level();
    if (!canBlockBreak(player, cell.location()) || !canBlockPlace(player, cell.location()) || ShovelInHand.resolve(player) == null
        || find(mine, cell) != null) {
      return Outcome.MISSED;
    }
    if (mine.size() >= byLevel(getConfig().maxArmedByLevel, level)) {
      HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".too_many"));
      return Outcome.MISSED;
    }
    if (!SpoilStore.spend(player, getConfig().spoilPerCharge)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    Charge charge = new Charge(player.uuid(), cell, level, AdaptApi.clock().millis() + getConfig().lifeMillis);
    mine.add(charge);
    charge.task.set(AdaptApi.scheduler().repeatAt(charge.center(), () -> watch(charge), getConfig().checkTicks,
        getConfig().checkTicks));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    ExcavationFidelity.cue(this, charge.center(), "buried_charge", FxArgs.builder().id("block", charge.block)
            .integer("phase", 0).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(crack(charge.block), 8, 0.3D, 0.5D, 0.3D, 0.2D, 0.03D)
            .sound(GRAVEL_PLACE, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  private static ParticleSpec crack(Id block) {
    return Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
  }

  private static Charge find(List<Charge> charges, BlockRef cell) {
    for (Charge charge : charges) {
      if (charge.x == cell.x() && charge.y == cell.y() && charge.z == cell.z()
          && charge.world.uid().equals(cell.world().uid())) {
        return charge;
      }
    }
    return null;
  }

  // ------------------------------------------------------------------- watch

  /** One check of a charge: its owner's range and the clock, its cell, then the column above it. */
  private void watch(Charge charge) {
    PlayerRef owner = AdaptApi.platform().host().player(charge.owner);
    if (owner == null || !owner.isOnline() || getActiveLevel(owner) <= 0
        || !owner.world().uid().equals(charge.world.uid())
        || owner.location().position().distanceSquared(charge.center().position())
        > getConfig().ownerRange * getConfig().ownerRange) {
      disarm(charge, true);
      return;
    }
    if (AdaptApi.clock().millis() >= charge.expires || !charge.cell().type().equals(charge.block)) {
      disarm(charge, false);
      return;
    }
    if (charge.sprung) {
      if (charge.wait > 0) {
        charge.wait -= getConfig().checkTicks;
      }
      if (charge.wait <= 0) {
        burst(charge, owner);
      }
      return;
    }
    if (steppedOn(owner, charge)) {
      charge.sprung = true;
      charge.wait = getConfig().delayTicks;
      return;
    }
    charge.age += getConfig().checkTicks;
    if (charge.age % getConfig().idleTicks < getConfig().checkTicks) {
      ExcavationFidelity.cue(this, charge.center(), "buried_charge", FxArgs.builder().id("block", charge.block)
              .integer("phase", 1).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
          (FxEmitter fx) -> fx.particle(crack(charge.block), 2, 0.3D, 0.6D, 0.3D, 0.1D, 0.01D));
    }
  }

  private boolean steppedOn(PlayerRef owner, Charge charge) {
    Box above = new Box(charge.x, charge.y + 1D, charge.z, charge.x + 1D, charge.y + 1.2D, charge.z + 1D);
    for (EntityRef entity : charge.world.entitiesIn(above, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (entity instanceof LivingRef living && hits(owner, living)) {
        return true;
      }
    }
    return false;
  }

  /** Hostile mobs only, and none the owner may not hurt, claimed, tamed or allied. */
  private boolean hits(PlayerRef owner, LivingRef living) {
    return Digging.hostile(living) && !TargetRules.claimed(living) && TargetRules.harmable(this, owner, living);
  }

  // ------------------------------------------------------------------- burst

  private void burst(Charge charge, PlayerRef owner) {
    if (!remove(charge)) {
      return;
    }
    double radius = byLevel(getConfig().radiusByLevel, charge.level);
    Vec3 center = charge.center().position();
    double damage = ExcavationEarthMover.scaledDamage(owner,
        byLevel(getConfig().damageByLevel, charge.level) / getConfig().referenceShovelDamage);
    int caught = 0;
    for (EntityRef entity : charge.world.nearbyEntities(center, radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || !hits(owner, living)) {
        continue;
      }
      Vec3 away = living.location().position().subtract(center).withY(0D);
      Vec3 push = (away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(getConfig().outwardVelocity))
          .withY(getConfig().liftVelocity);
      if (ExcavationHeave.heave(owner, living, damage, push, SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier)) {
        caught++;
      }
    }
    Id block = charge.block;
    ExcavationFidelity.cue(this, charge.center(), "buried_charge", FxArgs.builder().id("block", block).integer("phase", 2)
            .number("radius", radius).integer("caught", caught).build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(crack(charge.block), 24, radius / 2D, 0.3D, radius / 2D, 0.4D, 0.15D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.7F).sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.3F, 1.4F));
    chain(charge, owner, radius, center);
  }

  /** Sets off the owner's other charges inside the burst, nearest first, one chain step apart. */
  private void chain(Charge origin, PlayerRef owner, double radius, Vec3 center) {
    List<Charge> inside = new ArrayList<>();
    for (Charge other : armed.getOrDefault(origin.owner, List.of())) {
      if (!other.sprung && other.world.uid().equals(origin.world.uid())
          && other.center().position().distance(center) <= radius) {
        inside.add(other);
      }
    }
    inside.sort((Charge a, Charge b) -> Double.compare(a.center().position().distanceSquared(center),
        b.center().position().distanceSquared(center)));
    int step = 1;
    for (Charge next : inside) {
      next.sprung = true;
      AdaptApi.scheduler().runAt(next.center(), () -> burst(next, owner), (long) step * getConfig().chainTicks);
      step++;
    }
  }

  // ----------------------------------------------------------------- disarm

  private boolean remove(Charge charge) {
    List<Charge> mine = armed.get(charge.owner);
    TaskHandle handle = charge.task.getAndSet(null);
    if (handle != null) {
      handle.cancel();
    }
    return mine != null && mine.remove(charge);
  }

  /** Ends a charge that is still armed; {@code refund} gives back the share of its spoil the owner is owed. */
  private void disarm(Charge charge, boolean refund) {
    if (!remove(charge) || !refund) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(charge.owner);
    int back = (int) Math.floor(getConfig().spoilPerCharge * getConfig().disarmRefund);
    if (owner != null) {
      SpoilStore.refund(owner, back);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.isCancelled()) {
      return;
    }
    for (List<Charge> charges : armed.values()) {
      Charge charge = find(charges, e.block());
      if (charge != null) {
        disarm(charge, false);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    List<Charge> mine = armed.remove(player.uuid());
    if (mine == null) {
      return;
    }
    int back = (int) Math.floor(getConfig().spoilPerCharge * getConfig().disarmRefund);
    for (Charge charge : mine) {
      TaskHandle handle = charge.task.getAndSet(null);
      if (handle != null) {
        handle.cancel();
      }
      SpoilStore.refund(player, back);
    }
  }

  @Override
  public void unregister() {
    for (List<Charge> charges : armed.values()) {
      for (Charge charge : charges) {
        TaskHandle handle = charge.task.getAndSet(null);
        if (handle != null) {
          handle.cancel();
        }
      }
    }
    armed.clear();
    super.unregister();
  }

  int armed(PlayerRef player) {
    return armed.getOrDefault(player.uuid(), List.of()).size();
  }

  @ConfigDescription("Bury a charge pressed from satchel spoil; the first hostile to step on it is thrown up by the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Spoil a charge presses from the satchel.", impact = "Higher values make each charge cost more.")
    int spoilPerCharge = 16;
    @ConfigDoc(value = "Most charges armed at once at levels 1, 2 and 3.", impact = "Higher values let you cover more ground.")
    int[] maxArmedByLevel = {2, 3, 4};
    @ConfigDoc(value = "Burst radius in blocks at levels 1, 2 and 3.", impact = "Higher values hit and chain farther.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Burst damage at levels 1, 2 and 3 with an iron shovel; other shovels scale it as Earth Mover does.",
        impact = "Higher values hurt more.")
    double[] damageByLevel = {8D, 11D, 14D};
    @ConfigDoc(value = "Shovel damage the damage values are measured against, an iron shovel's.", impact = "Higher values weaken every burst.")
    double referenceShovelDamage = 4.5D;
    @ConfigDoc(value = "Milliseconds a charge stays armed.", impact = "Higher values keep charges waiting longer.")
    long lifeMillis = 600_000L;
    @ConfigDoc(value = "Blocks from a charge its owner must stay within.", impact = "Higher values let you wander farther from your charges.")
    double ownerRange = 48D;
    @ConfigDoc(value = "Share of a charge's spoil given back when it disarms from distance or logout.", impact = "Higher values refund more.")
    double disarmRefund = 0.5D;
    @ConfigDoc(value = "Ticks between checks of a charge.", impact = "Lower values spring sooner at a small cost.")
    int checkTicks = 5;
    @ConfigDoc(value = "Ticks between a mob stepping on a charge and the burst.", impact = "Higher values give a mob longer to walk off.")
    int delayTicks = 5;
    @ConfigDoc(value = "Ticks between one burst and the next charge it sets off.", impact = "Higher values stretch the chain out.")
    int chainTicks = 6;
    @ConfigDoc(value = "Ticks between the loose-soil puffs an armed charge gives off.", impact = "Lower values make charges easier to spot.")
    int idleTicks = 20;
    @ConfigDoc(value = "Upward speed a burst gives a mob, about three blocks of rise.", impact = "Higher values throw mobs higher.")
    double liftVelocity = 0.75D;
    @ConfigDoc(value = "Sideways speed a burst gives a mob, away from the cell.", impact = "Higher values throw mobs farther out.")
    double outwardVelocity = 0.5D;
    @ConfigDoc(value = "Ticks of Slowness a burst leaves on a mob.", impact = "Higher values slow mobs longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier a burst leaves on a mob, 1 being Slowness II.", impact = "Higher values slow mobs more.")
    int slowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{4000L, 4000L, 4000L};
    }
  }
}
