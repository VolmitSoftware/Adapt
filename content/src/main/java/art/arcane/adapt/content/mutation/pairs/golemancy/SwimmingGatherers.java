package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Golemancy leading Seaborne, second ability: Gatherer golems reach drops floating in water or sunk on the bottom
 * near them, wading as Dolphin's Grace moves you and drawing the drops in.
 */
public final class SwimmingGatherers extends PairAbility<SwimmingGatherers.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");

  public SwimmingGatherers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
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
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<GolemHandle> gatherers = Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.GATHERER));
    double reach = byLevel(getConfig().reachByLevel, use.level());
    for (GolemHandle golem : gatherers.subList(0, Math.min(gatherers.size(), getConfig().maxGolems))) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> wade(body, reach));
    }
    return Outcome.MISSED;
  }

  private void wade(MobRef body, double reach) {
    if (body.isInWater()) {
      body.addEffect(EffectInstance.of(DOLPHINS_GRACE, getConfig().graceTicks, 0));
    }
    int pulled = 0;
    for (EntityRef near : body.nearbyEntities(reach, reach, reach)) {
      if (pulled >= getConfig().maxItems) {
        return;
      }
      if (near instanceof ItemEntityRef item && item.isValid() && item.isInWater()) {
        Vec3 toward = body.location().add(0, 0.5D, 0).position().subtract(item.location().position());
        if (toward.length() > 1D) {
          Vec3 velocity = toward.normalize().multiply(getConfig().pullSpeed);
          AdaptApi.scheduler().runEntity(item, () -> item.setVelocity(velocity));
          pulled++;
        }
      }
    }
  }

  @ConfigDescription("Gatherer golems wade out for drops floating in water or sunk on the bottom near them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a Gatherer it reaches drops in water at levels 1, 2 and 3.", impact = "Higher values reach farther into water.")
    double[] reachByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Speed drops in water are drawn in at.", impact = "Higher values draw drops in faster.")
    double pullSpeed = 0.3D;
    @ConfigDoc(value = "Ticks of Dolphin's Grace a Gatherer in water gets each pulse.", impact = "Higher values keep golems swimming fast between pulses.")
    int graceTicks = 40;
    @ConfigDoc(value = "Most drops one Gatherer draws in per pulse.", impact = "Higher values clear more at once.")
    int maxItems = 16;
    @ConfigDoc(value = "Most Gatherers that wade at once.", impact = "Higher values cover more work areas.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which Gatherers wade.", impact = "Higher values reach farther work areas.")
    double radius = 96D;
  }
}
