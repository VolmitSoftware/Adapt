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
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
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
 * Discovery leading Seaborne, first ability: while you are in water, Sixth Sense finds shipwrecks, ocean ruins,
 * monuments and buried treasure farther away, and from level 2 Keen Eye outlines chests all around you.
 */
public final class SeafloorSurvey extends PassiveSurvey<SeafloorSurvey.Config> {
  private static final List<Id> SEA = List.of(Id.minecraft("shipwreck"), Id.minecraft("ocean_ruin"),
      Id.minecraft("ocean_monument"), Id.minecraft("buried_treasure"));

  private final SenseSweep sweep = new SenseSweep();
  private final Cooldowns pulses = cooldowns();

  public SeafloorSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(range(level), 0), 1);
    statLore(v, level >= getConfig().keenEyeFromLevel ? Format.f(getConfig().keenEyeReach, 0) : "-", 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || sweep.busy();
  }

  @Override
  public void onTick() {
    sweep.tick();
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isInWater() || player.isSwimming()) {
            survey(player);
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sweep.forget(e.player().uuid());
    pulses.clear(e.player().uuid());
    ViewerDisplayPort.current().clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    StringBuilder finds = new StringBuilder();
    List<StructureSense.Sensed> found = sweep.nearest(player, 1);
    if (!found.isEmpty()) {
      SenseSweep.show(this, player, "sea", found.get(0), (int) (getConfig().pulseMillis / 50L) + 10);
      finds.append(Math.round(found.get(0).x())).append(',').append(Math.round(found.get(0).z()));
    }
    if (!sweep.running(player)) {
      sweep.begin(player, range(level), SEA);
    }
    if (level >= getConfig().keenEyeFromLevel) {
      for (BlockRef block : KeenEyeFinds.around(player.eyeLocation(), getConfig().keenEyeReach, getConfig().maxOutlines,
          KeenEyeScan::isTarget)) {
        KeenEyeScan.glimmer(this, player, block,
            KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR,
            (int) (getConfig().pulseMillis / 50L) + 10);
        finds.append(';').append(block.pos());
      }
    }
    return finds.isEmpty() ? null : finds.toString();
  }

  @Override
  public void unregister() {
    sweep.close();
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  double range(int level) {
    return Math.min(getConfig().maxRange, getConfig().baseRange * Math.max(1D, byLevel(getConfig().rangeMultiplierByLevel, level)));
  }

  @ConfigDescription("While you are in water, Sixth Sense finds sea structures farther away and Keen Eye outlines chests all around.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sea structure search range before the multiplier, in blocks.", impact = "Higher values find sea structures farther away.")
    double baseRange = 160D;
    @ConfigDoc(value = "Search range multiplier at levels 1, 2 and 3.", impact = "Higher values search farther.")
    double[] rangeMultiplierByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Longest search range, in blocks.", impact = "Lower values bound the structure search work.")
    double maxRange = 600D;
    @ConfigDoc(value = "Milliseconds between survey pulses while in water.", impact = "Higher values search and outline less often.")
    long pulseMillis = 4000L;
    @ConfigDoc(value = "The level from which Keen Eye outlines chests all around you.", impact = "Lower values give the outlines sooner.")
    int keenEyeFromLevel = 2;
    @ConfigDoc(value = "Reach of the chest outlines, in blocks.", impact = "Higher values outline chests farther away.")
    double keenEyeReach = 16D;
    @ConfigDoc(value = "Most chests outlined per pulse.", impact = "Lower values send fewer outlines.")
    int maxOutlines = 8;
  }
}
