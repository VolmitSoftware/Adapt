package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Unarmed, second ability: a creature you grab as Grapple does, with a sneaking bare-hand hit, while you
 * burn catches fire and burns for as long as you hold on. Mutating Unarmed hands Grapple over to Seismic Throw, so the
 * grip is the ability's own.
 */
public final class BurningGrip extends PairAbility<BurningGrip.Config> {
  private static final int PULSE_TICKS = 20;
  private static final Vec3 HAND_OFFSET = new Vec3(0.0D, -0.5D, 1.3D);

  public BurningGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("torch"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerSecondByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext hit = resolveAttackContext(e);
    if (hit == null || !(hit.target() instanceof LivingRef target) || !gripping(hit.attacker())
        || !NetherKit.burning(hit.attacker()) || ItemKinds.isTool(hit.attacker().inventory().mainHand())
        || ItemKinds.isTool(hit.attacker().inventory().offHand())) {
      return;
    }
    fire(hit.attacker(), target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = byLevel(getConfig().damagePerSecondByLevel, use.level());
    target.setFireTicks(Math.max(target.fireTicks(), PULSE_TICKS * 2));
    long until = System.currentTimeMillis() + getConfig().holdMillis;
    if (HoldPort.current().available() && HoldPort.current().holding(target).isEmpty()) {
      HoldPort.current().begin(player, target, HoldSpec.builder(getConfig().maxHeldMass)
          .handOffset(HAND_OFFSET.multiply(player.hasAttribute(Attributes.SCALE) ? player.attributeValue(Attributes.SCALE) : 1D))
          .holderSlow(0.3D)
          .breakFree(HoldSpec.BreakFree.BY_MASS)
          .maxTicks((int) (getConfig().holdMillis / 50L))
          .build());
    }
    AdaptApi.scheduler().runEntity(target, () -> pulse(player, target, damage, until), PULSE_TICKS);
    return Outcome.lasting(target, (int) (getConfig().holdMillis / 50L));
  }

  private void pulse(PlayerRef player, LivingRef target, double damage, long until) {
    if (System.currentTimeMillis() > until || !player.isOnline() || !gripping(player) || !target.isValid()
        || target.isDead() || !NetherKit.within(player, target, getConfig().holdRange)) {
      return;
    }
    target.setFireTicks(Math.max(target.fireTicks(), PULSE_TICKS * 2));
    AbilityDamage.deal(target, damage, player);
    cue(target.location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.GRIP_SEAR, FxArgs.builder()
            .entity("holder", player.uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 5, 0.3D));
    AdaptApi.scheduler().runEntity(target, () -> pulse(player, target, damage, until), PULSE_TICKS);
  }

  private static boolean gripping(PlayerRef player) {
    return BindingRoute.vanilla(player, NetherDeclarations.Bindings.BURNING_GRIP) ? player.isSneaking()
        : BindingRoute.down(player, NetherDeclarations.Bindings.BURNING_GRIP);
  }

  @ConfigDescription("Creatures you Grapple while burning burn and take damage while you hold them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Heaviest creature a burning grip lifts and holds, where creatures can be held.", impact = "Higher values let you hold bigger creatures while they burn.")
    double maxHeldMass = 40D;
    @ConfigDoc(value = "Fire damage each second a creature stays held, at levels 1, 2 and 3.", impact = "Higher values burn held creatures faster.")
    double[] damagePerSecondByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Longest a hold keeps burning, in milliseconds.", impact = "Higher values let a long hold burn longer.")
    long holdMillis = 6000L;
    @ConfigDoc(value = "How far the held creature may be before the burn stops, in blocks.", impact = "Higher values keep burning a creature that drifts away.")
    double holdRange = 5D;
  }
}
