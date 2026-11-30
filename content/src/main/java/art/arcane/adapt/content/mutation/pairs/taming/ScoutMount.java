package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Taming leading Discovery, third ability: riding one of your mounts, Trailblazer's speed reward goes to the mount as
 * well.
 */
public final class ScoutMount extends PairAbility<ScoutMount.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public ScoutMount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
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
          }
        });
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
      return false;
    }
    int amplifier = level >= 3 ? reward.amplifier() : Math.min(reward.amplifier(), byLevel(getConfig().speedCapByLevel, level));
    mount.addEffect(EffectInstance.of(SPEED, getConfig().holdTicks, amplifier).withParticles(false));
    return true;
  }

  @ConfigDescription("Trailblazer's speed reward also goes to the mount you ride.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Speed amplifier the mount gets at levels 1 and 2, 0 for Speed I; level 3 matches your reward.", impact = "Higher values speed the mount more.")
    int[] speedCapByLevel = {0, 1};
    @ConfigDoc(value = "Ticks each refresh of the mount's Speed lasts.", impact = "Higher values keep it after the reward ends.")
    int holdTicks = 40;
  }
}
