package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Kinetics leading Nether, third ability: Quake Guard's brace also softens blasts and fireballs while it lasts. */
public final class QuakeShelter extends PairAbility<QuakeShelter.Config> {
  private static final Id CUE_SHELL = Id.adapt("kinetics/quake_shell");
  private static final Set<String> BLASTS = Set.of("explosion", "player_explosion", "fireball", "unattributed_fireball",
      "wither_skull", "fireworks");

  public QuakeShelter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
    requires(NetherGhastWard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && e.damage() > 0D && e.entity() instanceof PlayerRef p && blast(e) && getActiveLevel(p) > 0
        && KineticsKit.quakeBraced(p) && KineticsKit.learned(NetherGhastWard.ID, p) > 0) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().cutByLevel, use.level())));
    cue(use.player(), KineticsKit.cue(CUE_SHELL, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  private static boolean blast(EntityDamageEvent e) {
    return e.cause() == DamageCause.BLOCK_EXPLOSION || e.cause() == DamageCause.ENTITY_EXPLOSION
        || (e.damageType() != null && e.damageType().isMinecraft() && BLASTS.contains(e.damageType().path()));
  }

  @ConfigDescription("Quake Guard's brace also softens blasts and fireballs while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of blast damage cut during the brace at levels 1, 2 and 3.", impact = "Higher values make the brace a blast shelter.")
    double[] cutByLevel = {0.15D, 0.25D, 0.35D};
  }
}
