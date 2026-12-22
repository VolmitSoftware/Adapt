package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Hunter, third ability: when you kill a creature you held Apex Predator stacks on, the stacks jump to
 * the nearest burning or seared hostile creature, so the ramp keeps climbing through a pack instead of starting over.
 */
public final class KindledRamp extends PairAbility<KindledRamp.Config> {
  private static final Id SHOOT = Id.minecraft("entity.blaze.shoot");

  public KindledRamp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().keepShareByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || killer.uuid().equals(victim.uuid()) || getActiveLevel(killer) <= 0) {
      return;
    }
    ApexPredator apex = HunterKit.apex(killer);
    if (apex == null) {
      return;
    }
    int stacks = apex.ramps.stacks(killer.uuid(), victim.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    if (stacks <= 0) {
      return;
    }
    LivingRef next = nextQuarry(killer, victim, byLevel(getConfig().rangeByLevel, getActiveLevel(killer)));
    if (next != null) {
      fire(killer, next, victim.location(), false, new Carry(victim.location(), stacks));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Carry carry = context(Carry.class);
    LivingRef next = use.target();
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    if (carry == null || next == null || apex == null) {
      return Outcome.MISSED;
    }
    int kept = (int) Math.floor(carry.stacks() * byLevel(getConfig().keepShareByLevel, use.level()));
    if (kept <= 0 || apex.seedStacks(player, next, Math.max(1, kept)) <= 0) {
      return Outcome.MISSED;
    }
    Vec3 to = next.location().position().add(0D, next.height() * 0.5D, 0D).subtract(carry.from().position());
    cue(carry.from(), new FxCue(NetherDeclarations.Cues.KINDLED_RAMP, FxArgs.builder().vector("to", to).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .line(Particles.FLAME, to.x(), to.y(), to.z(), 8)
            .sound(SHOOT, 0.3F, 1.5F));
    return Outcome.QUIET;
  }

  /** The nearest burning or seared hostile natural creature, or a player you may fight, within {@code range}. */
  private @Nullable LivingRef nextQuarry(PlayerRef killer, LivingRef dead, double range) {
    Loc at = dead.location();
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      double distance = living.location().distanceSquared(at);
      if (distance > range * range || distance >= bestDistance || !carries(killer, dead, living)) {
        continue;
      }
      best = living;
      bestDistance = distance;
    }
    return best;
  }

  private boolean carries(PlayerRef killer, LivingRef dead, LivingRef candidate) {
    if (candidate.uuid().equals(dead.uuid()) || candidate.uuid().equals(killer.uuid()) || !candidate.isValid()
        || !NetherBurn.burningOrSeared(candidate) || !canDamageTarget(killer, candidate)
        || isProtectedFriendly(killer, candidate)) {
      return false;
    }
    if (candidate instanceof PlayerRef) {
      return true;
    }
    return candidate.has(EntityTrait.ENEMY) && !TargetRules.claimed(candidate) && !Mutations.farmed(killer, candidate);
  }

  private record Carry(Loc from, int stacks) {
  }

  @ConfigDescription("Killing a creature you built Apex Predator stacks on moves the stacks to the nearest burning hostile.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from the kill the next burning creature may be, in blocks, at levels 1, 2 and 3.", impact = "Higher values find the next quarry from further away.")
    double[] rangeByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Share of the stacks the next creature keeps, at levels 1, 2 and 3.", impact = "Higher values keep the ramp higher.")
    double[] keepShareByLevel = {0.6D, 0.8D, 1D};
  }
}
