package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.List;

/** Axes leading Swords, first ability: mobs caught in your axe's cleave start a Bloody Blade bleed. */
public final class RedArc extends PairAbility<RedArc.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef player, double damage) -> {
  });

  public RedArc(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().mobsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<LivingRef> side = AxesKit.cleaveTargets(arc, player, primary);
    SwordsBloodyBlade blade = owned(SwordsBloodyBlade.ID, SwordsBloodyBlade.class);
    long duration = blade == null || !blade.isEnabled() ? getConfig().durationMillis
        : blade.getDurationOfEffect(Math.max(1, AxesKit.level(player, blade)));
    int pulses = SwordBleed.procCount(duration);
    double damage = getConfig().damagePerPulse * byLevel(getConfig().strengthByLevel, use.level());
    int started = 0;
    for (LivingRef target : side) {
      if (started >= byLevel(getConfig().mobsByLevel, use.level())) {
        break;
      }
      if (bleed.start(target, player, damage, pulses)) {
        started++;
      }
    }
    if (started > 0) {
      AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_RED_ARC,
          AxesKit.arcArgs(player, AxesKit.cleaveRadius(player)), FxPriority.COMBAT, player, () -> {
          });
    }
    return started > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Mobs caught in your axe's cleave start a weaker Bloody Blade bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Cleaved mobs that start bleeding per swing at levels 1, 2 and 3.", impact = "Higher values open up bigger groups.")
    int[] mobsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Strength of the bleed next to a sword's own at levels 1, 2 and 3.", impact = "Higher values bleed harder.")
    double[] strengthByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Damage of a full-strength bleed pulse.", impact = "Higher values bleed harder.")
    double damagePerPulse = 1D;
    @ConfigDoc(value = "Bleed length in milliseconds when Bloody Blade is not registered.", impact = "Higher values bleed longer.")
    long durationMillis = 3_000L;
  }
}
