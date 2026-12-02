package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Hunter, first ability: a wither skull you throw seeks the creature your Blood Trail follows, one you
 * wounded below half health, and a kill with it can drop trophy materials and a head.
 */
public final class TrailingSkull extends PairAbility<TrailingSkull.Config> {
  private static final Map<Id, Id> HEADS = Map.of(
      Id.minecraft("zombie"), Id.minecraft("zombie_head"),
      Id.minecraft("skeleton"), Id.minecraft("skeleton_skull"),
      Id.minecraft("creeper"), Id.minecraft("creeper_head"),
      Id.minecraft("wither_skeleton"), Id.minecraft("wither_skeleton_skull"),
      Id.minecraft("piglin"), Id.minecraft("piglin_head"));
  private static final Rgb BLOOD_TRAIL = Rgb.of(0xB3202A);
  private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();

  public TrailingSkull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> {
      LivingRef trailed = getActiveLevel(player) > 0 ? trailed(player) : null;
      if (trailed != null) {
        fire(player, trailed, trailed.location(), false, skull);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().seekRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().trophyChanceByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(NetherKit.source(e.damager()) instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim instanceof PlayerRef || getActiveLevel(player) <= 0
        || victim.health() - e.finalDamage() > victim.maxHealth() / 2D) {
      return;
    }
    trails.put(player.uuid(), new Trail(victim, System.currentTimeMillis() + getConfig().trailMillis));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef trailed = trailed(player);
    if (trailed != null) {
      fire(player, trailed, trailed.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    LastDamage last = victim.lastDamage();
    PlayerRef player = last == null ? null : NetherKit.skullThrower(last.damager());
    if (player == null) {
      player = NetherSkullToss.lastThrower(victim);
    }
    if (e.platformCancelled() || player == null || victim instanceof PlayerRef || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, victim, victim.location(), Mutations.farmed(player, victim), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    trails.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent launch = context(ProjectileLaunchEvent.class);
    LivingRef target = use.target();
    Thrown real = context(Thrown.class);
    if (real != null && target != null) {
      if (!NetherKit.within(real.entity(), target, byLevel(getConfig().seekRangeByLevel, use.level()))) {
        return Outcome.MISSED;
      }
      SkullSteer.steer(real.entity(), target, getConfig().turn, getConfig().seekTicks);
      if (MarkPort.current().renders(use.player())) {
        MarkPort.current().entity("nether/trailing_skull", target.uuid().toString(), use.player(), target,
            MarkStyle.outline(BLOOD_TRAIL).seenThroughWalls(), getConfig().seekTicks);
      }
      return Outcome.INSTANT;
    }
    if (launch != null && target != null) {
      double range = byLevel(getConfig().seekRangeByLevel, use.level());
      if (!NetherKit.within(launch.projectile(), target, range)) {
        return Outcome.MISSED;
      }
      SkullSteer.steer(launch.projectile(), target, getConfig().turn, getConfig().seekTicks);
      fx(target.location().add(0D, target.height(), 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
          .burst(Particles.DAMAGE_INDICATOR, 4, 0.3D);
      return Outcome.INSTANT;
    }
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().trophyChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id type = death.entity().type();
    Id head = HEADS.get(type);
    if (head != null) {
      death.drops().add(NetherKit.item(head, 1));
    }
    death.drops().add(material(type));
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef trailed(PlayerRef player) {
    Trail trail = trails.get(player.uuid());
    if (trail == null || System.currentTimeMillis() > trail.until() || !trail.target().isValid() || trail.target().isDead()) {
      trails.remove(player.uuid());
      return null;
    }
    return trail.target();
  }

  private static ItemRef material(Id type) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    String path = type.path();
    Id material = path.contains("skeleton") ? Id.minecraft("bone")
        : path.contains("zombie") || path.contains("piglin") ? Id.minecraft("rotten_flesh")
        : path.contains("creeper") ? Id.minecraft("gunpowder")
        : Id.minecraft("leather");
    return NetherKit.item(material, 1 + random.nextInt(2));
  }

  private record Trail(LivingRef target, long until) {
  }

  @ConfigDescription("Thrown wither skulls seek the creature you wounded last, and their kills can drop trophies.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the trailed creature may be for the skull to seek it, in blocks, at levels 1, 2 and 3.", impact = "Higher values seek from further away.")
    double[] seekRangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Chance a skull kill drops trophies, at levels 1, 2 and 3.", impact = "Higher values drop trophies more often.")
    double[] trophyChanceByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long a wounded creature stays trailed, in milliseconds.", impact = "Higher values keep the trail longer.")
    long trailMillis = 30_000L;
    @ConfigDoc(value = "How sharply the skull turns each step, from 0 to 1.", impact = "Higher values home harder.")
    double turn = 0.3D;
    @ConfigDoc(value = "How long the skull keeps seeking, in ticks.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
  }
}
