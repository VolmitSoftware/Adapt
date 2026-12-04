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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedFloaters;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Swords, third ability: a creature your arrow lifts with Floaters is open to your falling swing: a
 * critical sword hit, the strike that sets off Crimson Cyclone, deals extra damage while it hangs in the air.
 */
public final class JugglingShot extends PairAbility<JugglingShot.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int LIFT_LIMIT = 256;
  private final Map<Lift, Long> lifted = new ConcurrentHashMap<>();

  public JugglingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    requires(RangedFloaters.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusDamageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void lift(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player != null && e.entity() instanceof LivingRef target && !target.hasEffect(LEVITATION) && getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && target.hasEffect(LEVITATION)) {
          WebLift.free(target);
          long now = AdaptApi.clock().tick();
          if (lifted.size() > LIFT_LIMIT) {
            lifted.values().removeIf((Long until) -> until < now);
          }
          lifted.put(new Lift(player.uuid(), target.uuid()), now + getConfig().liftTicks);
          RangedFidelity.outline(player, "juggling-" + target.uuid(), target, new Rgb(255, 200, 60), getConfig().liftTicks);
        }
      }, WebLift.CAGE_SPUN_TICKS);
      return;
    }
    if (e.isCancelled() || !e.isCritical() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef swinger)
        || !ItemKinds.isSword(swinger.inventory().mainHand()) || !(e.entity() instanceof LivingRef target)
        || !target.hasEffect(LEVITATION) || getActiveLevel(swinger) <= 0) {
      return;
    }
    Long until = lifted.get(new Lift(swinger.uuid(), target.uuid()));
    if (until != null && AdaptApi.clock().tick() <= until) {
      fire(swinger, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || use.target() == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().bonusDamageByLevel, use.level()));
    cue(use.target(), FxCue.of(RangedPairCues.JUGGLING_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.SWEEP_ATTACK, 1, 0.1D));
    return Outcome.INSTANT;
  }

  private record Lift(UUID player, UUID target) {
  }

  @ConfigDescription("A falling sword crit on a creature your arrow lifted deals extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra damage of the falling swing at levels 1, 2 and 3.", impact = "Higher values make the juggle hit harder.")
    double[] bonusDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks after the lift in which the swing counts.", impact = "Higher values give more time to close in.")
    int liftTicks = 100;
  }
}
