package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Blocking, first ability: a Hydro Jet with a shield in the off hand rams the first mob in its path. */
public final class RamJet extends PairAbility<RamJet.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public RamJet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand())) {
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
    double damage = byLevel(getConfig().damageByLevel, use.level());
    SeaborneKit.shock(target.location(), 2D, getConfig().shove, player);
    AdaptApi.scheduler().runEntity(target, () -> {
      AbilityDamage.deal(target, damage, player);
      target.setVelocity(heading.multiply(getConfig().shove).withY(0.25D));
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    });
    player.setCooldown(SHIELD, Math.max(player.cooldownTicks(SHIELD), getConfig().shieldCooldownTicks));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.RAM_IMPACT, FxArgs.builder().vector("direction", heading).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 20, 0D, 0D, 0D, 0.6D, 0.1D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 1F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet with a shield in your off hand rams the first mob in your path, shoving and slowing it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bash damage of the ram at levels 1, 2 and 3.", impact = "Higher values make rams hit harder.")
    double[] damageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Distance in blocks at which the jet reaches a mob.", impact = "Higher values ram from farther.")
    double reach = 1.8D;
    @ConfigDoc(value = "Ticks after the jet that a mob can still be rammed.", impact = "Higher values let longer jets land.")
    int watchTicks = 12;
    @ConfigDoc(value = "Shove strength in blocks per tick.", impact = "Higher values throw rammed mobs farther.")
    double shove = 1.4D;
    @ConfigDoc(value = "Ticks the rammed mob is slowed.", impact = "Higher values keep it slow longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier of the ram; 0 is Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks the shield cools down after a ram, as after a bash.", impact = "Higher values keep the shield down longer.")
    int shieldCooldownTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
