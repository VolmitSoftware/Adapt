package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Nether leading Axes, first ability: every creature a Sundering Cleave swing reaches, the struck one and the arc's,
 * is seared with hellfire, which hurts fire-immune mobs too. A target that was already burning or seared when the
 * swing landed takes extra shred stacks as well.
 */
public final class BrandCleave extends PairAbility<BrandCleave.Config> {
  /** Most struck creatures that get their own ember mark per swing; the sear itself reaches all of them. */
  private static final int MARKED = 6;
  private static final Id AXE_STRIP = Id.minecraft("item.axe.strip");
  private static final Id BLAZE_BURN = Id.minecraft("entity.blaze.burn");

  private Subscription cleaves = Subscription.NONE;

  public BrandCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_campfire"));
    requires(SunderingCleave.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    cleaves.cancel();
    cleaves = SunderingCleave.onCleave(this::cleaved);
  }

  @Override
  public void unregister() {
    cleaves.cancel();
    cleaves = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 1), 1);
    statLore(v, Format.duration(getConfig().searTicks * 50L, 0), 2);
    statLore(v, "+" + getConfig().extraShredOnBurning, 3);
  }

  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, cleave.primary(), cleave.primary().location(), false, cleave);
  }

  @Override
  public Outcome run(BlockUse use) {
    SunderingCleave.Cleave cleave = context(SunderingCleave.Cleave.class);
    PlayerRef player = use.player();
    SunderingCleave sunder = AxesKit.sunderingCleave(player);
    if (cleave == null || sunder == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> reached = new ArrayList<>(cleave.arcTargets().size() + 1);
    reached.add(cleave.primary());
    reached.addAll(cleave.arcTargets());
    double dps = byLevel(getConfig().searDpsByLevel, use.level());
    List<LivingRef> seared = new ArrayList<>(reached.size());
    for (LivingRef target : reached) {
      if (target.isDead() || !target.isValid()) {
        continue;
      }
      boolean burning = NetherBurn.burningOrSeared(target);
      boolean isPlayer = target instanceof PlayerRef;
      if (!NetherBurn.sear(this, target, isPlayer ? dps * getConfig().playerDpsShare : dps, getConfig().searTicks, player)) {
        continue;
      }
      seared.add(target);
      if (burning && !isPlayer && getConfig().extraShredOnBurning > 0) {
        sunder.shred(player, target, getConfig().extraShredOnBurning);
      }
    }
    if (seared.isEmpty()) {
      return Outcome.MISSED;
    }
    sweep(player, cleave, sunder, seared);
    return Outcome.QUIET;
  }

  /** The soul flame along the swing at the swinger's feet, and an ember mark on each struck creature. */
  private void sweep(PlayerRef player, SunderingCleave.Cleave cleave, SunderingCleave sunder, List<LivingRef> seared) {
    Loc feet = player.location();
    Vec3 look = player.eyeLocation().direction();
    double reach = AxeCleaveArc.reach(feet, cleave.primary(), cleave.arcTargets());
    double halfArc = sunder.getHalfArcDegrees(Math.max(1, cleave.level()));
    cue(feet, AxeCleaveArc.cue(NetherDeclarations.Cues.BRAND_CLEAVE, look, player.leftHanded(), reach, halfArc, seared.size()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          AxeCleaveArc.fallbackArc(fallback, Particles.SOUL_FIRE_FLAME, look, reach, halfArc, 10);
          ElementLooks.slashRig(this, feet.add(0D, AxeCleaveArc.WAIST, 0D), AxeCleaveArc.level(look), Vec3.UP, reach,
              halfArc * 0.6D, 8, SkillMaterial.NETHER_SOUL, FxKind.AESTHETIC, player);
          fallback.chord(AXE_STRIP, 0.7F, 0.6F, BLAZE_BURN, 0.25F, 1.2F);
        });
    FxCue mark = new FxCue(NetherDeclarations.Cues.BRAND_CLEAVE, FxArgs.builder().flag("seared", true).build());
    for (int index = 0; index < Math.min(MARKED, seared.size()); index++) {
      LivingRef target = seared.get(index);
      cue(target, mark, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .particle(Particles.SOUL_FIRE_FLAME, 3, 0D, target.height() * 0.5D, 0D, 0.25D, 0.01D)
          .particle(Particles.SMALL_FLAME, 2, 0D, target.height() * 0.6D, 0D, 0.2D, 0.01D));
    }
  }

  @ConfigDescription("Sundering Cleave swings sear every creature they reach, and burning targets take extra shred.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sear damage per second on each creature the cleave reaches, at levels 1, 2 and 3.", impact = "Higher values burn crowds down faster.")
    double[] searDpsByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "How long the sear lasts, in ticks; a new swing restarts it rather than stacking.", impact = "Higher values keep crowds burning longer.")
    int searTicks = 80;
    @ConfigDoc(value = "Extra shred stacks a target takes when it was already burning or seared as the swing landed.", impact = "Higher values strip armor faster from burning targets.")
    int extraShredOnBurning = 1;
    @ConfigDoc(value = "Share of the sear damage a player in the cleave takes.", impact = "Higher values make the sear stronger in PvP.")
    double playerDpsShare = 0.5D;
  }
}
