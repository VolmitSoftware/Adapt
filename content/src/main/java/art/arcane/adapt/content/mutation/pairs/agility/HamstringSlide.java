package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Trag'Oul, second ability: a slide into mobs cuts at their legs, laying Curse of Frailty's Weakness and
 * Slowness on each one it passes through.
 */
public final class HamstringSlide extends PairAbility<HamstringSlide.Config> {
  private static final Id CUE = Id.adapt("agility/hamstring");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public HamstringSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().curseTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().mobsByLevel, level)), 2);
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
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().curseTicksByLevel, use.level());
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().mobsByLevel, use.level()),
        () -> AgilityMoves.sliding(player), (LivingRef target) -> {
          if (getActiveDamageLevel(player, target) <= 0) {
            return false;
          }
          target.addEffect(EffectInstance.of(WEAKNESS, ticks, 0));
          target.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
          if (LayerPort.current().available()) {
            LayerPort.current().show(target, LayerSpec.of(AgilityMotionIds.LAYER_LIMP).forTicks(ticks));
          }
          cue(target.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.SCULK_SOUL, 4, 0.3D));
          return true;
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A slide into mobs lays Curse of Frailty's Weakness and Slowness on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the curse lasts at levels 1, 2 and 3.", impact = "Higher values keep mobs weak longer.")
    long[] curseTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Mobs one slide curses at levels 1, 2 and 3.", impact = "Higher values curse more of a crowd.")
    int[] mobsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks of the slide that curse.", impact = "Higher values curse further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a mob must come to be cursed, in blocks.", impact = "Higher values curse wider.")
    double reach = 1.5D;
  }
}
