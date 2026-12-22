package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Hunter, second ability: a slide into a creature pins it. A mob is rooted and takes Apex Predator
 * stacks from you at once; a player is only slowed and takes one.
 */
public final class SlidingTackle extends PairAbility<SlidingTackle.Config> {
  private static final Id CUE_TRIP = Id.adapt("agility/sliding_tackle");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SlidingTackle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onSlide(PlayerRef player) {
    PathSweep.followAll(player, getConfig().sweepTicks, getConfig().reach, 1, () -> AgilityMoves.sliding(player),
        (LivingRef target) -> pinnable(player, target) && fire(player, target, target.location(), false));
  }

  private boolean pinnable(PlayerRef player, LivingRef target) {
    return getActiveDamageLevel(player, target) > 0 && !TargetRules.isAlly(player, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    boolean human = target instanceof PlayerRef;
    if (human) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
      HunterRamp.raise(player, target, getConfig().playerStacks);
    } else {
      int ticks = (int) byLevel(getConfig().rootTicksByLevel, level);
      if (!TargetRules.isBoss(target)) {
        target.setVelocity(Vec3.ZERO);
        target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().rootAmplifier));
      }
      HunterRamp.raise(player, target, byLevel(getConfig().stacksByLevel, level));
    }
    int stacks = human ? getConfig().playerStacks : byLevel(getConfig().stacksByLevel, level);
    cue(target.location(), new FxCue(CUE_TRIP, AgilityMoves.args(this).integer("stacks", stacks).flag("player", human).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          MotionRigs.gust(this, target.location(), 0.3D, 1.5D, 9, SkillMaterial.AGILITY_AIR, FxKind.AESTHETIC, player);
          MotionRigs.impact(this, target.location().add(0D, 0.6D, 0D), 1.0D, SkillMaterial.HUNTER_BONE, 6, FxKind.AESTHETIC, player);
          fx.sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.8F, 0.9F);
        });
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "agility.sliding_tackle.pins", 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("A slide into a creature roots it and starts your damage ramp on it several stacks up; players are only slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a mob is rooted at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    long[] rootTicksByLevel = {30L, 40L, 50L};
    @ConfigDoc(value = "Slowness amplifier that roots a mob; 6 is Slowness VII.", impact = "Higher values cannot hold it tighter than 6.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Apex Predator stacks a mob starts with at levels 1, 2 and 3, up to the ramp's cap.", impact = "Higher values open the ramp further.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks a player is slowed.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on a player; 1 is Slowness II.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Apex Predator stacks a player starts with.", impact = "Higher values open the ramp further on players.")
    int playerStacks = 1;
    @ConfigDoc(value = "Ticks of the slide that can pin.", impact = "Higher values pin further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a creature must come to be pinned, in blocks.", impact = "Higher values pin wider.")
    double reach = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
