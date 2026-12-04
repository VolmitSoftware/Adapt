package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import art.arcane.adapt.platform.value.Rgb;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Golemancy, first ability: a Charge Lance hit at full speed calls your golems onto the target, and
 * each one's first hit on it carries part of your speed bonus.
 */
public final class LanceRally extends PairAbility<LanceRally.Config> {
  private static final Id CUE_RALLY = Id.adapt("kinetics/lance_rally");
  private static final Id CUE_CHARGE = Id.adapt("kinetics/golem_charge");
  private static final Rgb COMMAND = new Rgb(230, 190, 80);
  private static final int MAX_RALLIES = 64;
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Rally> rallies = new ConcurrentHashMap<>();

  public LanceRally(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    rallies.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    rallyHit(e);
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0) {
      return;
    }
    double speed = KineticsKit.speed(runs, combat.attacker());
    if (speed >= getConfig().fullSpeed) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, speed);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Double speed = context(Double.class);
    if (target == null || speed == null) {
      return Outcome.MISSED;
    }
    List<MobRef> golems = golems(p, byLevel(getConfig().golemRangeByLevel, use.level()), KineticsKit.MAX_CREATURES);
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    double bonus = byLevel(getConfig().shareByLevel, use.level())
        * KineticsChargeLance.chargeBonus(speed, 0D, getConfig().speedFactor, getConfig().bonusCap);
    long until = System.currentTimeMillis() + getConfig().commandMillis;
    boolean marks = MarkPort.current().renders(p);
    for (MobRef golem : golems) {
      if (marks) {
        MarkPort.current().line(getId().toString(), golem.uuid().toString(), p, golem.location().add(0D, 0.5D, 0D),
            target.location().add(0D, target.height() * 0.5D, 0D), MarkStyle.outline(COMMAND), 20);
      }
      AccentPort.current().play(golem, AccentPort.Accent.SWING);
      cue(golem, KineticsKit.cue(CUE_CHARGE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      if (rallies.size() < MAX_RALLIES) {
        rallies.put(golem.uuid(), new Rally(target.uuid(), bonus, until));
      }
      AdaptApi.scheduler().runEntity(golem, () -> GolemancyRuntime.brain(golem)
          .ifPresent((GolemBrain brain) -> brain.command(target, until)));
    }
    cue(target.location().add(0D, target.height(), 0D), KineticsKit.cue(CUE_RALLY, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.burst(Particles.CRIT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  private void rallyHit(EntityDamageByEntityEvent e) {
    if (rallies.isEmpty()) {
      return;
    }
    Rally rally = rallies.get(e.damager().uuid());
    if (rally == null || !rally.target().equals(e.entity().uuid())) {
      return;
    }
    rallies.remove(e.damager().uuid());
    if (rally.until() >= System.currentTimeMillis()) {
      e.setDamage(e.damage() * (1D + rally.bonus()));
    }
  }

  /** The player's awake golems within {@code radius}, nearest first, at most {@code cap}. */
  static List<MobRef> golems(PlayerRef player, double radius, int cap) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    List<MobRef> near = new ArrayList<>();
    if (registry.isEmpty()) {
      return near;
    }
    Loc at = player.location();
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (!handle.isRetired() && !handle.isDormant() && golem != null && golem.isValid() && !golem.isDead()
          && golem.location().sameWorld(at) && golem.location().distanceSquared(at) <= radius * radius) {
        near.add(golem);
      }
    }
    near.sort(Comparator.comparingDouble((MobRef golem) -> golem.location().distanceSquared(at)));
    return near.size() > cap ? new ArrayList<>(near.subList(0, cap)) : near;
  }

  private record Rally(UUID target, double bonus, long until) {
  }

  @ConfigDescription("A Charge Lance hit at full speed calls your golems onto the target with part of your speed bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to your golems at levels 1, 2 and 3, in blocks.", impact = "Higher values rally golems from farther away.")
    double[] golemRangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of your speed bonus each golem's first hit carries at levels 1, 2 and 3.", impact = "Higher values make the rallied hits harder.")
    double[] shareByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Least run speed for the rally, in blocks per tick.", impact = "Higher values need a faster sprint.")
    double fullSpeed = 0.26D;
    @ConfigDoc(value = "Speed bonus per block per tick of run speed, as Charge Lance counts it.", impact = "Higher values make speed worth more.")
    double speedFactor = 2D;
    @ConfigDoc(value = "Most speed bonus, as a share of damage.", impact = "Higher values allow harder rallied hits.")
    double bonusCap = 1.25D;
    @ConfigDoc(value = "Time the golems stay on the target and the bonus waits, in milliseconds.", impact = "Higher values give golems longer to reach it.")
    long commandMillis = 6000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
