package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Discovery leading Agility, second ability: while you hang on a wall latch, Keen Eye outlines chests and spawners
 * all around you, through the wall you cling to. In a mutated Agility line the latch is Skyrunner's, which stands in
 * for Wall Jump.
 */
public final class PerchedEye extends PassiveSurvey<PerchedEye.Config> {
  public PerchedEye(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(Skyrunner.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (skyrunner == null || !skyrunner.latch.anyLatched()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && skyrunner.latch.latched(player.uuid())) {
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    List<BlockRef> found = KeenEyeFinds.around(player.eyeLocation(), reach(level), getConfig().maxOutlines,
        KeenEyeScan::isTarget);
    for (BlockRef block : found) {
      KeenEyeScan.glimmer(this, player, block,
          KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR,
          getConfig().outlineTicks);
    }
    return found.isEmpty() ? null : found.size() + "@" + found.get(0).pos();
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("While you hang on a Wall Jump latch, Keen Eye outlines chests and spawners all around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the outline at levels 1, 2 and 3, in blocks.", impact = "Higher values outline containers farther away but scan more chunks.")
    double[] reachByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Most containers outlined per pulse.", impact = "Lower values send fewer outlines in container-dense areas.")
    int maxOutlines = 12;
    @ConfigDoc(value = "How long each outline shows, in ticks.", impact = "Higher values keep outlines up between pulses.")
    int outlineTicks = 30;
  }
}
