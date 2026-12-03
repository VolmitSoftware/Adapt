package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;

/**
 * Stealth leading Hunter, first ability: an unseen melee hit starts the ramp of Apex Predator, which stands in for
 * Predator Focus, part way up on the target and opens a Blood Trail on it, so the chase after an ambush hits hard from
 * the first swing. Apex Predator itself climbs and applies the ramp; this only seeds it.
 */
public final class StalkersRamp extends PairAbility<StalkersRamp.Config> {
  private static final GlowLayer TRAIL_LAYER = new GlowLayer(Id.adapt("glow/stealth_stalkers_ramp"), 75);
  private static final Rgb BLOOD_TRAIL = new Rgb(168, 24, 24);

  public StalkersRamp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().startShareByLevel, level), 0), 1);
  }

  /** Runs before Apex Predator's HIGH handler, so the hit that seeds the ramp already lands on it. */
  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !HunterRamp.ramps(e)) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    if (StealthKit.unseenBy(player, target)) {
      fire(player, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    seed(use.player(), target, use.level());
    if (!(target instanceof PlayerRef)) {
      trail(use.player(), target);
    }
    cue(target.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("pilfer")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .burst(Particles.DAMAGE_INDICATOR, 6, 0.3D));
    return Outcome.lasting(target, getConfig().trailTicks);
  }

  /** Marks the target for the attacker alone: a client outline, else a private glow lifted when the trail ends. */
  private void trail(PlayerRef player, LivingRef target) {
    int ticks = getConfig().trailTicks;
    if (UnarmedFx.outline("stealth/stalkers_ramp", player, target, BLOOD_TRAIL, ticks)
        || !ViewerGlowPort.current().set(TRAIL_LAYER, target, player, GlowColor.RED)) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> ViewerGlowPort.current().unset(TRAIL_LAYER, target, player), ticks);
  }

  /** Raises the focus ramp on {@code target} so the seeding hit lands at the level's share of the full ramp. */
  private void seed(PlayerRef player, LivingRef target, int level) {
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int start = Math.max(1, (int) Math.round(cap * byLevel(getConfig().startShareByLevel, level)));
    long now = System.currentTimeMillis();
    if (apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), now) < start - 1) {
      apex.ramps.set(player.uuid(), target.uuid(), start - 1, now);
    }
  }

  @ConfigDescription("An unseen hit starts Apex Predator's focus ramp on the target part way up and marks it with a blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Apex Predator's full ramp an ambush starts at, at levels 1, 2 and 3.", impact = "Higher values make the first hits stronger.")
    double[] startShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long the blood trail marks the target, in ticks.", impact = "Higher values keep the target outlined longer.")
    int trailTicks = 200;
  }
}
