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
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Swords, third ability: shoot a creature out of the air, mid-leap, knocked up or levitating, and your
 * next jumping critical sword hit on it within a few seconds deals extra damage.
 */
public final class JugglingShot extends PairAbility<JugglingShot.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int LIFT_LIMIT = 256;
  private static final Set<String> FLYERS = Set.of("bat", "phantom", "ghast", "blaze", "vex", "allay", "bee", "parrot",
      "ender_dragon", "wither", "breeze");
  private final Map<Lift, Long> lifted = new ConcurrentHashMap<>();

  public JugglingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusDamageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void lift(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player != null && e.entity() instanceof LivingRef target && getActiveLevel(player) > 0) {
      if (!TargetRules.harmable(this, player, target)) {
        return;
      }
      if (airborne(target)) {
        mark(player, target);
      } else if (target.isOnGround() && carriesSword(player) && TargetRules.movable(player, target)) {
        mark(player, target);
        double lift = byLevel(getConfig().launchByLevel, getActiveLevel(player));
        AdaptApi.scheduler().runEntity(target, () -> {
          if (target.isValid() && !target.isDead() && player.isOnline() && AdaptApi.scheduler().owns(player)
              && TargetRules.harmable(this, player, target) && TargetRules.movable(player, target)) {
            target.setVelocity(target.velocity().withY(lift));
          }
        }, 1L);
      } else {
        // Floaters and Hunter's Web levitate at MONITOR, after this handler, so a lift by this same arrow shows later.
        AdaptApi.scheduler().runEntity(target, () -> {
          if (target.isValid() && target.hasEffect(LEVITATION)) {
            mark(player, target);
          }
        }, WebLift.CAGE_SPUN_TICKS);
      }
      return;
    }
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef swinger)
        || (!e.isCritical() && !swinger.isSprinting()) || !ItemKinds.isSword(swinger.inventory().mainHand()) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(swinger) <= 0) {
      return;
    }
    Lift lift = new Lift(swinger.uuid(), target.uuid());
    Long until = lifted.get(lift);
    if (until != null && AdaptApi.clock().tick() <= until && lifted.remove(lift, until)) {
      if (target.hasEffect(LEVITATION)) {
        WebLift.free(target);
      }
      fire(swinger, target, target.location(), false, e);
    }
  }

  /** Levitating, or off the ground in open air: mid-leap, knocked up or falling, and not a creature that flies anyway. */
  private static boolean airborne(LivingRef target) {
    return target.hasEffect(LEVITATION) || (!target.isOnGround() && !target.isInWater() && !target.isInLava()
        && !target.isClimbing() && !FLYERS.contains(target.type().path()));
  }

  private static boolean carriesSword(PlayerRef player) {
    for (int slot = 0; slot < 9; slot++) {
      if (ItemKinds.isSword(player.inventory().item(slot))) {
        return true;
      }
    }
    return false;
  }

  private void mark(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    if (lifted.size() > LIFT_LIMIT) {
      lifted.values().removeIf((Long until) -> until < now);
    }
    lifted.put(new Lift(player.uuid(), target.uuid()), now + getConfig().liftTicks);
    RangedFidelity.outline(player, "juggling-" + target.uuid(), target, new Rgb(255, 200, 60), getConfig().liftTicks);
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

  @ConfigDescription("Carry a sword on your hotbar to launch grounded creatures with arrows. Follow a launched or airborne hit with a sprinting sword cut or critical hit for extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lift of a grounded mob shot while you have a sword ready.", impact = "Higher values give the archer more time to close.")
    double[] launchByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra damage of the falling swing at levels 1, 2 and 3.", impact = "Higher values make the juggle hit harder.")
    double[] bonusDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks after the arrow hit in which the swing counts.", impact = "Higher values give more time to close in.")
    int liftTicks = 100;
  }
}
