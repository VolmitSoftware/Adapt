package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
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
 * Agility leading Swords, second ability: a slide past creatures with a sword drawn cuts at their legs and slows them
 * as Hamstring does, even ones standing still.
 */
public final class LowSlash extends PairAbility<LowSlash.Config> {
  private static final Id CUE_SLASH = Id.adapt("agility/low_slash");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public LowSlash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().creaturesByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50L, 0), 2);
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
    return getActiveLevel(player) > 0 && ItemKinds.isSword(player.inventory().mainHand());
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().slowTicksByLevel, use.level());
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().creaturesByLevel, use.level()),
        () -> AgilityMoves.sliding(player), (LivingRef target) -> slash(player, target, ticks));
    return Outcome.INSTANT;
  }

  private boolean slash(PlayerRef player, LivingRef target, int ticks) {
    if (getActiveDamageLevel(player, target) <= 0) {
      return false;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(AgilityMotionIds.LAYER_LIMP).forTicks(ticks));
    }
    cue(target.location(), AgilityMoves.cue(CUE_SLASH, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0D, 0.3D, 0D, 0D, 0D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 1.6F));
    return true;
  }

  @ConfigDescription("A slide past creatures with a sword drawn slows them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creatures one slide cuts at levels 1, 2 and 3.", impact = "Higher values slow more of a crowd.")
    int[] creaturesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks a cut creature stays slowed at levels 1, 2 and 3.", impact = "Higher values hold them back longer.")
    long[] slowTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Slowness amplifier of the cut, 0 for Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks of the slide that cut.", impact = "Higher values cut further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a creature must come to be cut, in blocks.", impact = "Higher values cut wider.")
    double reach = 1.5D;
  }
}
