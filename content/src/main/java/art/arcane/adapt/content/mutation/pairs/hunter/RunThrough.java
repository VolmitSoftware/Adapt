package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Kinetics, third ability: a fast Lancer hit that kills or badly wounds keeps your run going and
 * skewers the next creature in line, pinning it with Lancer's slowness.
 */
public final class RunThrough extends PairAbility<RunThrough.Config> {
  /** Ticks after Lancer's hit in which the damage event still belongs to it. */
  private static final long HIT_TICKS = 2L;
  private final RecentStep steps = new RecentStep(playerState());
  private final Map<UUID, Hit> hits = playerState();
  private Subscription lance = Subscription.NONE;

  public RunThrough(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("diamond_spear"), Id.minecraft("end_rod")));
    requires(Lancer.ID, StalkersTrail.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    lance = Lancer.onLanceHit(this::lanced);
  }

  @Override
  public void unregister() {
    lance.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      steps.record(e);
    }
  }

  /** Lancer's hit finished: remembers it when it came fast enough. */
  private void lanced(PlayerRef player, LivingRef target, double speed, double damage) {
    if (speed >= getConfig().minSpeed && getActiveLevel(player) > 0 && requirementsMet(player)) {
      hits.put(player.uuid(), new Hit(target.uuid(), AdaptApi.clock().tick()));
    }
  }

  /** After the hit's damage is settled: does it kill or leave the target under the wound line. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || hits.isEmpty()) {
      return;
    }
    Hit hit = hits.get(player.uuid());
    if (hit == null || !hit.target().equals(e.entity().uuid())) {
      return;
    }
    hits.remove(player.uuid(), hit);
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AdaptApi.clock().tick() - hit.tick() > HIT_TICKS
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    double left = target.health() - e.finalDamage();
    if (left <= 0D || left < target.maxHealth() * getConfig().woundedBelow) {
      fire(player, target, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef first = use.target();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    if (first == null || hit == null || lancer == null) {
      return Outcome.MISSED;
    }
    Vec3 from = first.location().add(0D, first.height() * 0.5D, 0D).position();
    Vec3 along = from.subtract(player.location().add(0D, player.height() * 0.5D, 0D).position());
    if (along.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    keepSpeed(player);
    Vec3 line = along.normalize();
    int level = use.level();
    LivingRef next = nextInLine(player, first, from, line, byLevel(getConfig().reachByLevel, level));
    if (next == null) {
      return Outcome.MISSED;
    }
    double amount = hit.finalDamage() * byLevel(getConfig().shareByLevel, level);
    if (!blocked(player, next)) {
      AbilityDamage.deal(next, amount, player);
    }
    lancer.pin(player, next);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc struck = FxAnchors.contact(next, first.location());
    cue(first.location().add(0D, first.height() * 0.5D, 0D), new FxCue(HunterPairCues.RUN_THROUGH,
            FxArgs.builder().vector("to", struck.position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.CRIT, struck.x(), struck.y(), struck.z(), 8)
            .chord(Sounds.ITEM_TRIDENT_HIT, 0.7F, 1.0F, Sounds.ITEM_TRIDENT_HIT, 0.5F, 1.4F));
    addStat(player, "hunter.run-through.skewers", 1);
    return Outcome.QUIET;
  }

  /** Next tick, puts back the ground speed the player ran at before the hit. */
  private void keepSpeed(PlayerRef player) {
    Vec3 step = steps.step(player);
    if (step.lengthSquared() < 1.0E-8D) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline()) {
        player.setVelocity(new Vec3(step.x(), player.velocity().y(), step.z()));
      }
    }, 1);
  }

  /** The nearest creature the player may hurt within {@code reach} blocks past {@code from} along {@code line}. */
  private LivingRef nextInLine(PlayerRef player, LivingRef first, Vec3 from, Vec3 line, double reach) {
    double span = reach + getConfig().lineWidth;
    LivingRef best = null;
    double bestAlong = Double.MAX_VALUE;
    for (EntityRef entity : first.world().entitiesIn(Box.around(from, span, span, span),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef creature = (LivingRef) entity;
      if (creature.uuid().equals(player.uuid()) || creature.uuid().equals(first.uuid()) || !creature.isValid()
          || creature.isDead() || !TargetRules.harmable(this, player, creature)) {
        continue;
      }
      Vec3 offset = creature.location().add(0D, creature.height() * 0.5D, 0D).position().subtract(from);
      double ahead = offset.dot(line);
      double aside = offset.subtract(line.multiply(ahead)).length();
      if (ahead > 0D && ahead <= reach && aside <= getConfig().lineWidth + creature.width() * 0.5D && ahead < bestAlong) {
        best = creature;
        bestAlong = ahead;
      }
    }
    return best;
  }

  /** A raised shield facing the charge stops the pass-through hit. */
  private boolean blocked(PlayerRef player, LivingRef next) {
    return next instanceof PlayerRef rival && rival.isBlocking() && BlockingShields.held(this, rival)
        && BlockingShields.inFront(rival, player);
  }

  private record Hit(UUID target, long tick) {
  }

  @ConfigDescription("A fast Lancer hit that kills or badly wounds keeps your speed and also strikes the next creature ahead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks past the first target that the spear still reaches at levels 1, 2 and 3.", impact = "Higher values skewer creatures farther down the line.")
    double[] reachByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the first hit's damage the second creature takes at levels 1, 2 and 3.", impact = "Higher values make the skewer hit harder.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Slowest spear hit that runs through, in blocks per tick.", impact = "Higher values need a faster charge.")
    double minSpeed = 0.3D;
    @ConfigDoc(value = "Share of its maximum health a creature must be left under for the hit to run through.", impact = "Higher values let healthier targets be run through.")
    double woundedBelow = 0.5D;
    @ConfigDoc(value = "How far to either side of the charge line a creature still counts as in line, in blocks.", impact = "Higher values catch creatures farther off the line.")
    double lineWidth = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
