package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Swords leading Ranged, third ability: an Executioner's Edge kill pulls your arrows stuck in the body back to you. */
public final class PulledShafts extends PairAbility<PulledShafts.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final int MAX_STUCK = 16;
  private static final int MAX_TRACKED = 256;

  private final FallenKills kills = new FallenKills();
  private final Map<UUID, Stuck> stuck = new ConcurrentHashMap<>();

  public PulledShafts(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(SwordsExecutionersEdge.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    kills.noteHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onArrow(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef arrow) || !ARROW.equals(arrow.type())
        || e.finalDamage() <= 0D || arrow.pierceLevel() > 0
        || !(arrow.shooter() instanceof PlayerRef shooter) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(shooter) <= 0 || !RangedArrowRecovery.claim(arrow)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (stuck.size() >= MAX_TRACKED) {
      stuck.values().removeIf((Stuck entry) -> entry.until() < now);
    }
    long until = now + getConfig().memoryMillis;
    stuck.merge(target.uuid(), new Stuck(shooter.uuid(), 1, until), (Stuck old, Stuck next) ->
        old.shooter().equals(next.shooter()) && old.until() >= now
            ? new Stuck(old.shooter(), Math.min(MAX_STUCK, old.count() + 1), until) : next);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Stuck entry = stuck.remove(e.entity().uuid());
    PlayerRef killer = kills.executioner(e);
    if (killer == null || entry == null || !entry.shooter().equals(killer.uuid())
        || entry.until() < System.currentTimeMillis() || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), entry);
  }

  @Override
  public Outcome run(BlockUse use) {
    Stuck entry = context(Stuck.class);
    if (entry == null) {
      return Outcome.MISSED;
    }
    int arrows = Math.min(entry.count(), byLevel(getConfig().arrowsByLevel, use.level()));
    PlayerRef player = use.player();
    FallenKills.give(player, AdaptApi.platform().host().items().create(ARROW, arrows), use.center());
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.PULLED_SHAFTS, FxArgs.builder().vector("from", use.center().position()).integer("arrows", arrows).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 4, 0.2D, 0.3D, 0.2D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  record Stuck(UUID shooter, int count, long until) {
  }

  @ConfigDescription("Executioner's Edge kills pull the arrows you shot into the body back into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most arrows one kill pulls back, at levels 1, 2 and 3.", impact = "Higher values recover more arrows.")
    int[] arrowsByLevel = {2, 4, 6};
    @ConfigDoc(value = "How long an arrow you shot counts as stuck in a creature, in milliseconds.", impact = "Higher values recover arrows from longer fights.")
    long memoryMillis = 60_000L;
  }
}
