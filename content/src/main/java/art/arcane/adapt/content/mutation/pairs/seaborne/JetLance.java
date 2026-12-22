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
import art.arcane.adapt.api.item.ItemKinds;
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

/** Seaborne leading Kinetics, first ability: a Hydro Jet into a mob with a trident or spear lands a Charge Lance hit. */
public final class JetLance extends PairAbility<JetLance.Config> {
  public JetLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0 || !(ItemKinds.isTrident(player.inventory().mainHand()) || ItemKinds.isSpear(player.inventory().mainHand()))) {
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
    double damage = getConfig().chargeDamage * byLevel(getConfig().speedShareByLevel, use.level());
    SeaborneKit.shock(target.location(), 2D, getConfig().knockback, player);
    AdaptApi.scheduler().runEntity(target, () -> {
      AbilityDamage.deal(target, damage, player);
      target.setVelocity(heading.multiply(getConfig().knockback).withY(0.3D));
    });
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.LANCE_IMPACT, FxArgs.builder().vector("direction", heading).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 16, 0D, 0D, 0D, 0.5D, 0.1D)
        .sound(Sounds.ITEM_TRIDENT_HIT, 1F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet into a mob with a trident or spear in hand counts as a charge and lands a Charge Lance hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of a Charge Lance hit at full running speed.", impact = "Higher values make jet lances hit harder.")
    double chargeDamage = 8D;
    @ConfigDoc(value = "Share of full running speed a jet counts as at levels 1, 2 and 3.", impact = "Higher values make jet lances hit harder.")
    double[] speedShareByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Distance in blocks at which the jet reaches a mob.", impact = "Higher values land lances from farther.")
    double reach = 1.8D;
    @ConfigDoc(value = "Ticks after the jet that a creature can still be reached.", impact = "Higher values let longer jets land.")
    int watchTicks = 12;
    @ConfigDoc(value = "Knockback of the lance in blocks per tick.", impact = "Higher values knock mobs farther.")
    double knockback = 1.2D;
  }
}
