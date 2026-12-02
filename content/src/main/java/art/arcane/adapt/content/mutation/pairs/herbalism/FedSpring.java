package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Herbalism leading Kinetics, second ability: a meal puts spring in your legs, so you jump higher for a while. */
public final class FedSpring extends PairAbility<FedSpring.Config> {
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private final Map<UUID, Long> springs = new ConcurrentHashMap<>();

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

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    Long until = springs.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      springs.remove(player.uuid(), until);
      return;
    }
    HerbalismFidelity.cue(this, e.from(), "sprout_puff", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter ignored) -> {
        });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    springs.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().lastsMillisByLevel, use.level()) / 50L);
    int amplifier = Math.max(0, (byLevel(getConfig().blocksByLevel, use.level()) * 2) - 1);
    player.addEffect(EffectInstance.of(JUMP_BOOST, ticks, amplifier).withParticles(false));
    springs.put(player.uuid(), System.currentTimeMillis() + (ticks * 50L));
    HerbalismFidelity.cue(this, player.location(), "spring_coil", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> NatureLooks.sproutsRig(this, player.location(), 0.2D, 0.6D, 12, NatureLooks.GRASS,
            FxKind.AESTHETIC, player));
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
