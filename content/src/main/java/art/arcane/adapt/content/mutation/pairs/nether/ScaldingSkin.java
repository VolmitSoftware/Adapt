package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Seaborne, second ability: soaked through, you count as burning for Magma Skin, so your melee hits
 * deal a share of its bonus and scald the target without fire touching you.
 */
public final class ScaldingSkin extends PairAbility<ScaldingSkin.Config> {
  public ScaldingSkin(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50L, 1), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherMagmaRetort.isMelee(e.cause())) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null || NetherKit.burning(hit.attacker()) || !SeaborneWet.isWet(hit.attacker())) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = NetherKit.magmaBonus(player) * byLevel(getConfig().bonusShareByLevel, use.level());
    e.setDamage(e.damage() + bonus);
    NetherMagmaRetort.burn(target, byLevel(getConfig().burnTicksByLevel, use.level()));
    cue(target.location().add(0D, 0.8D, 0D),
        new FxCue(NetherDeclarations.Cues.SCALD,
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.CLOUD, 6, 0.3D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While wet, melee hits deal part of Magma Skin's bonus and scald the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Magma Skin's bonus damage a wet hit deals, at levels 1, 2 and 3.", impact = "Higher values hit harder while wet.")
    double[] bonusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long a scalded target burns, in ticks, at levels 1, 2 and 3.", impact = "Higher values burn targets longer.")
    int[] burnTicksByLevel = {60, 90, 120};
  }
}
