package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Unarmed, first ability: a Hydro Jet that ends at a creature with empty hands lands a Sucker Punch. */
public final class JetPunch extends PairAbility<JetPunch.Config> {
  public JetPunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0 || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      for (LivingRef mob : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (canDamageTarget(player, mob)) {
          fire(player, mob, mob.location(), false, heading);
          return false;
        }
      }
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    Vec3 heading = context(Vec3.class);
    if (target == null || heading == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = getConfig().punchDamage * (1D + byLevel(getConfig().bonusByLevel, use.level()));
    AdaptApi.scheduler().runEntity(target, () -> {
      AbilityDamage.deal(target, damage, player);
      target.setVelocity(heading.multiply(getConfig().knockback).withY(0.3D));
    });
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.JET_PUNCH_IMPACT, FxArgs.builder().vector("direction", heading).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 16, 0D, 0D, 0D, 0.5D, 0.1D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 1F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet with empty hands that ends at a creature lands a Sucker Punch at jet speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of the punch before the jet bonus.", impact = "Higher values make jet punches hit harder.")
    double punchDamage = 4D;
    @ConfigDoc(value = "Extra punch damage at jet speed at levels 1, 2 and 3.", impact = "Higher values make jet punches hit harder.")
    double[] bonusByLevel = {0.35D, 0.5D, 0.75D};
    @ConfigDoc(value = "Distance in blocks at which the jet reaches a creature.", impact = "Higher values land punches from farther.")
    double reach = 1.8D;
    @ConfigDoc(value = "Ticks after the jet that a creature can still be reached.", impact = "Higher values let longer jets land.")
    int watchTicks = 12;
    @ConfigDoc(value = "Knockback of the punch in blocks per tick.", impact = "Higher values knock creatures farther.")
    double knockback = 1.2D;
  }
}
