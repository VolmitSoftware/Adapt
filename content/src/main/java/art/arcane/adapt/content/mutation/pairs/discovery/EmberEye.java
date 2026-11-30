package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Discovery leading Nether, first ability: in the Nether, Keen Eye also outlines ancient debris, gilded blackstone and
 * chests through the rock around you, on a slow pulse.
 */
public final class EmberEye extends PassiveSurvey<EmberEye.Config> {
  private static final Set<Id> TREASURE = Set.of(Id.minecraft("ancient_debris"), Id.minecraft("gilded_blackstone"));
  private static final Rgb DEBRIS = new Rgb(170, 90, 60);
  private static final Rgb GILDED = new Rgb(255, 190, 40);

  private final Cooldowns pulses = cooldowns();

  public EmberEye(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ancient_debris"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
    statLore(v, Format.duration(getConfig().pulseMillis, 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.world().environment() == Environment.NETHER
          && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.clear(e.player().uuid());
    ViewerDisplayPort.current().clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    int reach = reach(level);
    int ticks = (int) (getConfig().pulseMillis / 50L) + 20;
    List<BlockRef> treasure = KeenEyeFinds.blocksAround(player.location(), reach, getConfig().maxOutlines, TREASURE::contains);
    for (BlockRef block : treasure) {
      KeenEyeScan.glimmer(this, player, block,
          Id.minecraft("ancient_debris").equals(block.type()) ? DEBRIS : GILDED, ticks);
    }
    List<BlockRef> chests = KeenEyeFinds.around(player.location(), reach, getConfig().maxOutlines,
        KeenEyeScan::isTarget);
    for (BlockRef block : chests) {
      KeenEyeScan.glimmer(this, player, block, DiscoveryKeenEye.CHEST_COLOR, ticks);
    }
    if (treasure.isEmpty() && chests.isEmpty()) {
      return null;
    }
    return (treasure.isEmpty() ? "" : treasure.get(0).pos().toString()) + ";" + (chests.isEmpty() ? "" : chests.get(0).pos().toString());
  }

  @Override
  public void unregister() {
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("In the Nether, Keen Eye also outlines ancient debris, gilded blackstone and chests through rock around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach through rock at levels 1, 2 and 3, in blocks.", impact = "Higher values find treasure farther away but scan more blocks.")
    int[] reachByLevel = {6, 10, 16};
    @ConfigDoc(value = "Milliseconds between pulses.", impact = "Higher values scan less often.")
    long pulseMillis = 10_000L;
    @ConfigDoc(value = "Most blocks of each kind outlined per pulse.", impact = "Lower values send fewer outlines.")
    int maxOutlines = 12;
  }
}
