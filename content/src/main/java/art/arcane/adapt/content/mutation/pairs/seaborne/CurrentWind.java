package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Seaborne leading Agility, second ability: sprint swimming builds Wind Up, kept for a few seconds after you climb out. */
public final class CurrentWind extends PairAbility<CurrentWind.Config> {
  private static final String SLOT = "current-wind";
  private static final long TICK_MILLIS = 500L;

  private final Map<UUID, Wind> winds = playerState();

  public CurrentWind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().storedShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> step(player, System.currentTimeMillis()));
      }
    }
  }

  void step(PlayerRef player, long now) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      winds.remove(player.uuid());
      return;
    }
    Wind wind = winds.computeIfAbsent(player.uuid(), (UUID ignored) -> new Wind());
    double cap = byLevel(getConfig().storedShareByLevel, level);
    if (player.isSwimming() && player.isSprinting()) {
      wind.share = Math.min(cap, wind.share + getConfig().buildPerSecond * TICK_MILLIS / 1000D);
      wind.swamAt = now;
      return;
    }
    if (player.isInWater() || wind.share <= 0D) {
      return;
    }
    if (now - wind.swamAt > byLevel(getConfig().holdMillisByLevel, level)) {
      wind.share = 0D;
      return;
    }
    if (player.isSprinting() && player.isOnGround()) {
      fire(player, null, player.location(), false, wind);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Wind wind = context(Wind.class);
    if (wind == null || wind.share <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
        getConfig().topSpeedBonus * wind.share, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().carryTicks);
    wind.share = 0D;
    cue(player.location(), new FxCue(SeaborneDeclarations.Cues.CURRENT_WIND, FxArgs.builder()
            .integer("ticks", getConfig().carryTicks).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 8, 0D, 0.1D, 0D, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    winds.remove(e.player().uuid());
  }

  static final class Wind {
    private double share;
    private long swamAt;
  }

  @ConfigDescription("Sprint swimming builds your Wind Up as land sprinting does, so you climb out of the water already at speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Wind Up's top speed sprint swimming can store at levels 1, 2 and 3.", impact = "Higher values climb out faster.")
    double[] storedShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "How long the stored speed waits for you to start running, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values give more time to climb out.")
    long[] holdMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Movement speed of Wind Up's top speed, as a share of base speed.", impact = "Higher values make the carried speed faster.")
    double topSpeedBonus = 0.4D;
    @ConfigDoc(value = "Share of top speed built per second of sprint swimming.", impact = "Higher values build speed faster.")
    double buildPerSecond = 0.2D;
    @ConfigDoc(value = "Ticks the carried speed lasts once you run.", impact = "Higher values keep the speed longer.")
    int carryTicks = 60;
  }
}
