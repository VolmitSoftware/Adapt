package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Axes leading Ranged, third ability: an axe hit on a floating mob, as Floaters lifts them, ends its Levitation and
 * slams it down, dealing slam damage when it lands.
 */
public final class FellingBlow extends PairAbility<FellingBlow.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");

  public FellingBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().slamByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null && hit.target().hasEffect(LEVITATION)) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.hasEffect(LEVITATION)) {
      return Outcome.MISSED;
    }
    target.removeEffect(LEVITATION);
    target.setVelocity(new Vec3(0D, -getConfig().slamSpeed, 0D));
    land(use.player(), target, byLevel(getConfig().slamByLevel, use.level()), getConfig().maxWaitTicks);
    return Outcome.INSTANT;
  }

  private void land(PlayerRef player, LivingRef target, double damage, int ticksLeft) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    if (target.isOnGround()) {
      target.setNoDamageTicks(0);
      AbilityDamage.deal(target, damage, player);
      AxeFidelity.shock(target.location(), Math.max(1.5D, target.width() * 2D), 0.8D, player);
      return;
    }
    if (ticksLeft > 0) {
      AdaptApi.scheduler().runEntity(target, () -> land(player, target, damage, ticksLeft - 2), 2);
    }
  }

  @ConfigDescription("An axe hit on a levitating mob ends the Levitation and slams it into the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the slam deals on landing at levels 1, 2 and 3.", impact = "Higher values make the slam hurt more.")
    double[] slamByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Downward speed of the slam, in blocks per tick.", impact = "Higher values bring the mob down faster.")
    double slamSpeed = 1.5D;
    @ConfigDoc(value = "Most ticks to wait for the mob to land before the slam is dropped.", impact = "Raise it for very high floaters.")
    int maxWaitTicks = 60;
  }
}
