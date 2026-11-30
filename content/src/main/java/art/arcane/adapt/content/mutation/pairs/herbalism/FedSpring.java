package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

/** Herbalism leading Kinetics, second ability: a meal puts spring in your legs, so you jump higher for a while. */
public final class FedSpring extends PairAbility<FedSpring.Config> {
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  public FedSpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && HerbalismHungryHippo.isFood(e.item().type())) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().lastsMillisByLevel, use.level()) / 50L);
    int amplifier = Math.max(0, (byLevel(getConfig().blocksByLevel, use.level()) * 2) - 1);
    player.addEffect(EffectInstance.of(JUMP_BOOST, ticks, amplifier).withParticles(false));
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).ring(Particles.CLOUD, 0.6D, 8, 0.1D);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Eating lets you jump higher for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra jump height at levels 1, 2 and 3, in blocks; each block is two Jump Boost levels.", impact = "Higher values jump higher.")
    int[] blocksByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long the spring lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the spring longer.")
    long[] lastsMillisByLevel = {20_000L, 30_000L, 40_000L};
  }
}
