package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Seaborne, second ability: Floaters works the other way underwater: a creature your arrow hits in the
 * water is dragged down instead of lifted and cannot swim back up for a moment.
 */
public final class SinkerArrows extends PairAbility<SinkerArrows.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int SUNK_LIMIT = 32;
  private final Map<UUID, Sunk> sunk = new ConcurrentHashMap<>();

  public SinkerArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().dragBlocksByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().noSwimTicksByLevel, level) * 50D, 1), 2);
  }

  @Override
  public boolean hasTickDemand() {
    return !sunk.isEmpty();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || !target.isInWater() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(target, () -> target.removeEffect(LEVITATION), 1L);
    double drop = byLevel(getConfig().dragBlocksByLevel, use.level());
    int sinkTicks = byLevel(getConfig().noSwimTicksByLevel, use.level());
    if (HunterFidelity.registered()) {
      target.addEffect(EffectInstance.of(AdaptIds.Effects.SINKING, sinkTicks, Math.max(0, (int) Math.round(drop) - 1)));
      cue(target, FxCue.of(RangedPairCues.SINKER_ARROWS), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.BUBBLE, 10, 0.4D));
      return Outcome.INSTANT;
    }
    target.setVelocity(new Vec3(target.velocity().x(), -Math.sqrt(drop) * getConfig().dragSpeedPerRootBlock, target.velocity().z()));
    if (sunk.size() < SUNK_LIMIT || sunk.containsKey(target.uuid())) {
      sunk.put(target.uuid(), new Sunk(target, AdaptApi.clock().tick() + byLevel(getConfig().noSwimTicksByLevel, use.level())));
    }
    cue(target, FxCue.of(RangedPairCues.SINKER_ARROWS), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.BUBBLE, 10, 0.4D));
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Sunk> it = sunk.values().iterator();
    while (it.hasNext()) {
      Sunk held = it.next();
      if (now > held.untilTick() || !held.target().isValid() || held.target().isDead()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(held.target(), () -> {
        Vec3 v = held.target().velocity();
        if (held.target().isInWater() && v.y() > 0D) {
          held.target().setVelocity(v.withY(0D));
        }
      });
    }
  }

  private record Sunk(LivingRef target, long untilTick) {
  }

  @ConfigDescription("Arrow hits on creatures in water drag them down, and they cannot swim back up for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks a hit drags the creature down at levels 1, 2 and 3.", impact = "Higher values sink it deeper.")
    double[] dragBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks the creature cannot swim up at levels 1, 2 and 3.", impact = "Higher values hold it under longer.")
    int[] noSwimTicksByLevel = {60, 90, 120};
    @ConfigDoc(value = "Downward speed per square root block of drag, in blocks per tick.", impact = "Higher values pull harder.")
    double dragSpeedPerRootBlock = 0.35D;
  }
}
