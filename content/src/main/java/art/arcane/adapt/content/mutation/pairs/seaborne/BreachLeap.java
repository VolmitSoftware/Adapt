package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Seaborne leading Kinetics, second ability: swimming fast up out of the water throws you high, with Moon Jump's lift. */
public final class BreachLeap extends PairAbility<BreachLeap.Config> {
  private static final long SWIM_GRACE_MILLIS = 400L;

  private final Map<UUID, Long> swimmingAt = playerState();

  public BreachLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (PredictedMotion.available()) {
      int level = getActiveLevel(player);
      PredictedMotion.sync(player, SeaborneDeclarations.Kernels.BREACH_LEAP, level <= 0 ? null : new MotionTuning(level,
          Map.of("lift", Math.sqrt(2D * getConfig().gravity * byLevel(getConfig().heightByLevel, level)),
              "exit", getConfig().riseSpeed, "gravity", getConfig().leapGravity,
              "cooldown", cooldownMillis(level) / 50D)));
      return;
    }
    if (getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    if (player.isSwimming() && player.isSprinting()) {
      swimmingAt.put(player.uuid(), now);
      return;
    }
    Long swam = swimmingAt.get(player.uuid());
    if (swam == null || player.isInWater() || e.to() == null || e.to().y() - e.from().y() <= getConfig().riseSpeed
        || now - swam > SWIM_GRACE_MILLIS) {
      return;
    }
    swimmingAt.remove(player.uuid());
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double height = byLevel(getConfig().heightByLevel, use.level());
    double lift = Math.sqrt(2D * getConfig().gravity * height);
    player.setVelocity(player.velocity().withY(Math.max(player.velocity().y(), lift)));
    player.setFallDistance(0F);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.SPLASH, 16, 0D, 0D, 0D, 0.5D, 0.1D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.7F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sprint-swimming up out of the water throws you clear with Moon Jump's height, enough to clear a dock or a boat.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra height of the leap in blocks at levels 1, 2 and 3.", impact = "Higher values throw you higher.")
    double[] heightByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Upward speed in blocks per tick that marks you as rising out of the water.", impact = "Higher values need a steeper exit.")
    double riseSpeed = 0.1D;
    @ConfigDoc(value = "Gravity used to turn height into speed, in blocks per tick squared.", impact = "Higher values give stronger leaps for the same height.")
    double gravity = 0.08D;
    @ConfigDoc(value = "Share of gravity during a predicted leap, where the client predicts movement.", impact = "Lower values float the leap longer, as Moon Jump does.")
    double leapGravity = 0.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
