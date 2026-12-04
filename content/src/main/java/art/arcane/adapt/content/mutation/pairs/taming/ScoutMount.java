package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Discovery, third ability: riding one of your mounts, Trailblazer's speed reward goes to the mount as
 * well. Where movement is predicted the mount's own kernel carries the pace, so the speed-up shows on the frame.
 */
public final class ScoutMount extends PairAbility<ScoutMount.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id MOVEMENT_SPEED = Id.minecraft("movement_speed");
  private final Map<UUID, Integer> paced = new ConcurrentHashMap<>();

  public ScoutMount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(DiscoveryTrailblazer.ID);
    MotionLedger.onReset(this, (ScoutMount self, PlayerRef player) -> self.paced.remove(player.uuid()));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 3 ? "Trailblazer" : Format.f(byLevel(getConfig().speedCapByLevel, level) + 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.vehicle() != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          LivingRef mount = mount(player);
          if (mount != null) {
            fire(player, null, mount.location(), false, mount);
          } else {
            unpace(player);
          }
        });
      } else if (player != null) {
        unpace(player);
      }
    }
  }

  /** The mount of yours the player rides, or null. */
  private static @Nullable LivingRef mount(PlayerRef player) {
    return player.vehicle() instanceof LivingRef mount && PetEvents.ownedBy(mount, player) ? mount : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mount = context(LivingRef.class);
    return mount != null && share(use.player(), mount, use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Gives {@code mount} the rider's Trailblazer Speed; false when the rider has none. */
  boolean share(PlayerRef player, LivingRef mount, int level) {
    EffectInstance reward = player.effect(SPEED);
    if (reward == null || PetEvents.level(DiscoveryTrailblazer.ID, player) <= 0) {
      unpace(player);
      return false;
    }
    int amplifier = level >= 3 ? reward.amplifier() : Math.min(reward.amplifier(), byLevel(getConfig().speedCapByLevel, level));
    if (pace(player, mount, amplifier)) {
      return true;
    }
    mount.addEffect(EffectInstance.of(SPEED, getConfig().holdTicks, amplifier).withParticles(false));
    return true;
  }

  /** Hands the mount's kernel the Speed pace at {@code amplifier}; false where movement is not predicted. */
  private boolean pace(PlayerRef player, LivingRef mount, int amplifier) {
    MotionPort motion = MotionLedger.port();
    double base = mount.attributeValue(MOVEMENT_SPEED);
    if (!motion.available() || Double.isNaN(base)) {
      return false;
    }
    Integer before = paced.put(player.uuid(), amplifier);
    if (before == null || before != amplifier) {
      double pace = base * getConfig().paceScale * (1D + (0.2D * (amplifier + 1)));
      motion.grant(player, TamingDeclarations.KERNEL_SCOUT, new MotionTuning(1, Map.of("pace", pace)));
    }
    return true;
  }

  private void unpace(PlayerRef player) {
    if (paced.remove(player.uuid()) != null) {
      MotionLedger.port().revoke(player, TamingDeclarations.KERNEL_SCOUT);
    }
  }

  @Override
  public void unregister() {
    paced.clear();
    super.unregister();
  }

  @ConfigDescription("Trailblazer's speed reward also goes to the mount you ride.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Speed amplifier the mount gets at levels 1 and 2, 0 for Speed I; level 3 matches your reward.", impact = "Higher values speed the mount more.")
    int[] speedCapByLevel = {0, 1};
    @ConfigDoc(value = "Ticks each refresh of the mount's Speed lasts.", impact = "Higher values keep it after the reward ends.")
    int holdTicks = 40;
    @ConfigDoc(value = "Blocks per tick a mount covers per point of its movement speed attribute.", impact = "Higher values make the shared pace faster.")
    double paceScale = 2.2D;
  }
}
