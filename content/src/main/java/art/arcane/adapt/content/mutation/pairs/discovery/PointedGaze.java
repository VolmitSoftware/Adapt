package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.overseer.GolemSignal;
import art.arcane.adapt.content.adaptation.golemancy.OverseerRules;
import art.arcane.adapt.content.golem.overseer.Overseer;
import art.arcane.adapt.content.golem.overseer.OverseerSignal;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Golemancy, third ability: hold an Insight look on a hostile creature for a moment and your golems
 * nearby go for it, as an Overseer attack signal would send them.
 */
public final class PointedGaze extends PairAbility<PointedGaze.Config> {
  private static final Rgb PING = new Rgb(120, 220, 255);
  private final GazeTimer gaze = new GazeTimer();

  public PointedGaze(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(gazeMillis(level), 1), 1);
    statLore(v, Format.f(reach(level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          int level = getActiveLevel(player);
          GazeTimer.Gaze look = level <= 0 ? null : gaze.look(player, getConfig().gazeRange);
          if (look != null && look.target().has(EntityTrait.ENEMY) && look.heldMillis(System.currentTimeMillis()) >= gazeMillis(level)) {
            gaze.forget(player.uuid());
            fire(player, look.target(), null, false);
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null || PairGolems.near(player, reach(use.level()), 1, PointedGaze::fights).isEmpty()) {
      return Outcome.MISSED;
    }
    for (GolemHandle golem : PairGolems.near(player, reach(use.level()), getConfig().maxPingLines, PointedGaze::fights)) {
      MobRef body = golem.entity();
      if (body != null) {
        MarkViews.tether(getId().toString(), "ping-" + golem.id(), player, body.location().add(0D, body.height() * 0.6D, 0D),
            target.location().add(0D, target.height() * 0.6D, 0D), PING, 30);
      }
    }
    Overseer.dispatch(new OverseerSignal(player.uuid(), GolemSignal.SIC, player.location(), reach(use.level()), null, target,
        System.currentTimeMillis() + getConfig().holdMillis, null, (EntityRef reached) -> {
        }));
    return Outcome.INSTANT;
  }

  private static boolean fights(GolemHandle golem) {
    return OverseerRules.combatCapable(golem.body(), golem.state().cores());
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  long gazeMillis(int level) {
    return Math.max(0L, byLevel(getConfig().gazeMillisByLevel, level));
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("Hold your look on a hostile creature and your golems nearby attack it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most command lines drawn from golems to the target on a client with the mod.", impact = "Higher values draw a line from more golems.")
    int maxPingLines = 6;
    @ConfigDoc(value = "How long you hold the look at levels 1, 2 and 3, in milliseconds.", impact = "Lower values send golems faster.")
    long[] gazeMillisByLevel = {1500L, 1000L, 500L};
    @ConfigDoc(value = "Reach of the signal at levels 1, 2 and 3, in blocks.", impact = "Higher values send golems from farther away.")
    double[] reachByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "How long golems keep after the creature, in milliseconds.", impact = "Higher values keep golems on it longer.")
    long holdMillis = 10_000L;
    @ConfigDoc(value = "Farthest a creature can be marked from, in blocks.", impact = "Higher values mark from farther away.")
    double gazeRange = 24D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
