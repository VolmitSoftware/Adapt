package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Nether, third ability: every parry against a melee attacker withers it and stops it healing for
 * the same time. Players get Wither I and half the time.
 */
public final class WitheringParry extends ShieldAbility<WitheringParry.Config> {
  private static final Id WITHER = Id.minecraft("wither");
  private static final long MILLIS_PER_TICK = 50L;

  public WitheringParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.witherTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.f(c.amplifier + 1, 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef) && canDamageTarget(defender, attacker)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    boolean player = attacker instanceof PlayerRef;
    int ticks = (int) Math.round(byLevel(c.witherTicksByLevel, use.level()) * (player ? c.playerTimeShare : 1D));
    int amplifier = player ? c.playerAmplifier : c.amplifier;
    AdaptApi.scheduler().runEntity(attacker, () -> attacker.addEffect(EffectInstance.of(WITHER, ticks, amplifier)));
    Witherblade blade = owned(Witherblade.ID, Witherblade.class);
    if (blade != null) {
      blade.stopHealing(attacker, ticks * MILLIS_PER_TICK);
    }
    FxArgs args = FxArgs.builder().vector("direction", attacker.location().position().subtract(defender.location().position()))
        .number("height", attacker.height()).build();
    GuardFx.cue(this, attacker, BlockingDeclarations.CUE_WITHER_PARRY, args, FxPriority.COMBAT, FxKind.AESTHETIC, defender,
        (FxEmitter fallback) -> fallback.particle(Particles.SMOKE, 6, 0, attacker.height() * 0.6D, 0, 0.2D, 0.01D)
            .particle(Particles.SOUL, 3, 0, attacker.height() * 0.6D, 0, 0.2D, 0.02D)
            .sound(Id.minecraft("entity.wither_skeleton.hurt"), 0.35F, 0.8F));
    return Outcome.QUIET;
  }

  @ConfigDescription("Every parry withers the attacker and stops it healing for the same time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Wither, and of no healing, at levels 1, 2 and 3.", impact = "Higher values wither and block healing longer.")
    int[] witherTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Wither amplifier on a creature; 1 is Wither II.", impact = "Higher values rot faster.")
    int amplifier = 1;
    @ConfigDoc(value = "Wither amplifier on a player; 0 is Wither I.", impact = "Higher values rot players faster.")
    int playerAmplifier = 0;
    @ConfigDoc(value = "Share of the time a player attacker is withered and kept from healing.", impact = "Higher values affect players longer.")
    double playerTimeShare = 0.5D;
  }
}
