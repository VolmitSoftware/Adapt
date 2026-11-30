package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Golemancy, second ability: staying by your iron golem underwater refills your air. */
public final class DivingBell extends PairAbility<DivingBell.Config> {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final int TICKS_PER_BUBBLE = 30;

  public DivingBell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("conduit"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 1);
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
        withPlayerThread(player, () -> breathe(player));
      }
    }
  }

  void breathe(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isInWater() || player.remainingAir() >= player.maximumAir()) {
      return;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().reach)) {
      if (IRON_GOLEM.equals(nearby.type())
          && GolemancyRuntime.handle(nearby).map(GolemHandle::owner).filter(player.uuid()::equals).isPresent()) {
        player.setRemainingAir(Math.min(player.maximumAir(),
            player.remainingAir() + byLevel(getConfig().bubblesByLevel, level) * TICKS_PER_BUBBLE));
        fx(player.eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).column(Particles.BUBBLE, 3, 0.5D);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Standing near your iron golem underwater refills your air, as if Organic Oxygen Tank drew it from the golem.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles refilled each second at levels 1, 2 and 3; a full bar holds 10.", impact = "Higher values keep you under longer.")
    int[] bubblesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Distance to your golem in blocks.", impact = "Higher values let you stray farther from it.")
    double reach = 3D;
  }
}
