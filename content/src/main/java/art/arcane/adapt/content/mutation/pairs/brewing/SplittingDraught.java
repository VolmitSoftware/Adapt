package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSwings;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Brewing leading Axes, first ability: while a Strength or Haste brew of yours runs, your Cleave hits everything in its
 * arc for a full share of your blow instead of its own share, the arc is wider, and each creature it hits takes extra
 * Sunder. A mutated Axes line cleaves through Sundering Cleave, so this takes over that swing's arc.
 */
public final class SplittingDraught extends PairAbility<SplittingDraught.Config> {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id HASTE = Id.minecraft("haste");
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);

  public SplittingDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void unregister() {
    arc.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fullShareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().widerByLevel, level), 0), 2);
  }

  /** The Strength or Haste of a potion {@code player} brewed and drank, still running, or null. */
  private static EffectInstance splitter(PlayerRef player) {
    EffectInstance strength = Brews.ownBrew(player, STRENGTH);
    return strength != null ? strength : Brews.ownBrew(player, HASTE);
  }

  /** Before Sundering Cleave's own handler: the swing's arc is taken over when the brew runs. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef primary)
        || !AxeSwings.primary(e) || getActiveLevel(player) <= 0 || splitter(player) == null) {
      return;
    }
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    if (cleave != null) {
      fire(player, primary, primary.location(), Mutations.farmed(player, primary), new Swing(cleave, primary, e.damage()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    PlayerRef player = use.player();
    EffectInstance brew = splitter(player);
    if (swing == null || brew == null) {
      return Outcome.MISSED;
    }
    SunderingCleave cleave = swing.cleave();
    swing.cleave().suppressArc(player);
    int cleaveLevel = Math.max(1, cleave.getActiveLevel(player));
    double half = Math.min(180D, cleave.getHalfArcDegrees(cleaveLevel) * (1D + byLevel(getConfig().widerByLevel, use.level())));
    double radius = AxesKit.cleaveRadius(player);
    List<LivingRef> targets = arc.targets(player, swing.primary(), radius, half, cleave.getMaxTargets(),
        cleave.preferenceEnabled(player, AxePreferences.PLAYERS), cleave.ignoresPassive(player));
    if (targets.isEmpty()) {
      return Outcome.MISSED;
    }
    double own = cleave.getDamageShare(cleaveLevel);
    double full = byLevel(getConfig().fullShareByLevel, use.level());
    long now = System.currentTimeMillis();
    for (LivingRef target : targets) {
      boolean human = target instanceof PlayerRef;
      double share = Math.max(own, human ? Math.min(full, getConfig().playerShareCap) : full);
      int stacks = human ? 1 : getConfig().sunderStacks;
      arc.strike(target, player, swing.damage() * share, now, (LivingRef struck) -> AxesKit.addSunder(player, struck, stacks));
    }
    AdaptApi.scheduler().runEntity(player, () -> damageHand(player, getConfig().durabilityCost));
    draw(player, brew, half, radius);
    return Outcome.QUIET;
  }

  private void draw(PlayerRef player, EffectInstance brew, double half, double radius) {
    Rgb color = BrewFx.color(List.of(brew));
    Vec3 look = AxeCleaveArc.level(player.eyeLocation().direction());
    FxArgs args = FxArgs.builder().number("yaw", player.location().yaw()).number("half", half).number("radius", radius)
        .color("color", color).build();
    cue(player.location(), new FxCue(BrewingDeclarations.Cues.SPLITTING_DRAUGHT, args), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
          AxeCleaveArc.fallbackArc(fallback, BrewFx.swirl(color), look, radius, half, 10);
          fallback.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.8F, 1.0F, Sounds.ITEM_AXE_STRIP, 0.35F, 1.2F);
        });
  }

  private record Swing(SunderingCleave cleave, LivingRef primary, double damage) {
  }

  @ConfigDescription("While your Strength or Haste brew runs, your Cleave hits its whole wider arc for a full share and adds Sunder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your hit each Cleave target takes at levels 1, 2 and 3, when that is more than Cleave's own share.", impact = "Higher values make every secondary target take more.")
    double[] fullShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "How much wider Cleave's arc gets at levels 1, 2 and 3.", impact = "Higher values reach more creatures around you.")
    double[] widerByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "Most of your hit a player takes from a Cleave target share.", impact = "Higher values make group PvP deadlier.")
    double playerShareCap = 0.6D;
    @ConfigDoc(value = "Sunder stacks each creature the arc hits gains; Sundering Cleave gives one on its own.", impact = "Higher values strip armor faster.")
    int sunderStacks = 2;
    @ConfigDoc(value = "Axe durability one widened swing wears.", impact = "Higher values wear the axe faster.")
    int durabilityCost = 1;
  }
}
