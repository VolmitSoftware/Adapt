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
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Golemancy leading Rift, third ability: Gatherer golems pull nearby drops to them on a pulse, as Void Magnet does. */
public final class MagnetGatherers extends PairAbility<MagnetGatherers.Config> {
  public MagnetGatherers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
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
    List<GolemHandle> gatherers = Golems.near(use.player(), getConfig().reach, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.GATHERER));
    double r = byLevel(getConfig().radiusByLevel, use.level());
    for (GolemHandle golem : gatherers.subList(0, Math.min(gatherers.size(), getConfig().maxGolems))) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> pull(body, r));
    }
    return Outcome.MISSED;
  }

  private void pull(MobRef body, double r) {
    int pulled = 0;
    for (EntityRef near : body.nearbyEntities(r, r, r)) {
      if (pulled >= getConfig().maxItems) {
        return;
      }
      if (near instanceof ItemEntityRef item && item.isValid()) {
        Vec3 toward = body.location().add(0, 0.5D, 0).position().subtract(item.location().position());
        if (toward.length() > getConfig().closeEnough) {
          Vec3 velocity = toward.normalize().multiply(getConfig().pullSpeed);
          AdaptApi.scheduler().runEntity(item, () -> item.setVelocity(velocity));
          pulled++;
        }
      }
    }
  }

  @ConfigDescription("Gatherer golems pull nearby drops to them on a pulse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a Gatherer its pull reaches at levels 1, 2 and 3.", impact = "Higher values pull drops from farther.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Speed drops are pulled at.", impact = "Higher values pull drops in faster.")
    double pullSpeed = 0.4D;
    @ConfigDoc(value = "Blocks from the golem at which a drop is left alone.", impact = "Higher values stop pulling sooner.")
    double closeEnough = 1D;
    @ConfigDoc(value = "Most drops one Gatherer pulls per pulse.", impact = "Higher values clear bigger piles at once.")
    int maxItems = 16;
    @ConfigDoc(value = "Most Gatherers that pull at once.", impact = "Higher values cover more work areas at once.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which Gatherers pull.", impact = "Higher values reach farther work areas.")
    double reach = 96D;
  }
}
