package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Discovery leading Excavation, first ability: Sixth Sense also tracks buried treasure and suspicious sand or gravel
 * near you, with direction and distance on the action bar.
 */
public final class BuriedLead extends PassiveSurvey<BuriedLead.Config> {
  private static final List<Id> BURIED = List.of(Id.minecraft("buried_treasure"));

  private final SenseSweep sweep = new SenseSweep();
  private final Cooldowns pulses = cooldowns();

  public BuriedLead(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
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
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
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
    int reach = reach(level);
    Loc at = player.location();
    Lead lead = null;
    List<StructureSense.Sensed> chests = sweep.nearest(player, 1);
    if (!chests.isEmpty()) {
      lead = new Lead(chests.get(0).symbol() + " " + chests.get(0).name(), chests.get(0).x(), chests.get(0).z());
    }
    List<BlockRef> blocks = KeenEyeFinds.around(at, reach, 1, PairFinds::suspicious);
    if (!blocks.isEmpty()) {
      BlockRef block = blocks.get(0);
      Lead near = new Lead("◇ " + text("suspicious").resolve(), block.x() + 0.5D, block.z() + 0.5D);
      if (lead == null || near.distanceSquared(at) < lead.distanceSquared(at)) {
        lead = near;
      }
    }
    if (!sweep.running(player)) {
      sweep.begin(player, reach, BURIED);
    }
    if (lead == null || lead.distanceSquared(at) > (double) reach * reach) {
      return null;
    }
    double dx = lead.x() - at.x();
    double dz = lead.z() - at.z();
    double distance = Math.max(1D, Math.sqrt((dx * dx) + (dz * dz)));
    HudStatus.ambient(player, this, TextFormat.AQUA + lead.name() + " " + TextFormat.YELLOW
        + DiscoverySixthSense.compassDirection(dx, dz) + " " + TextFormat.GRAY + Math.round(distance));
    DiscoverySixthSense.pointTowards(this, player, "buried", dx / distance, dz / distance, distance,
        (int) (getConfig().pulseMillis / 50L) + 10);
    return lead.name() + "@" + Math.round(lead.x()) + "," + Math.round(lead.z());
  }

  @Override
  public void unregister() {
    sweep.close();
    ViewerDisplayPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  private record Lead(String name, double x, double z) {
    double distanceSquared(Loc at) {
      double dx = x - at.x();
      double dz = z - at.z();
      return (dx * dx) + (dz * dz);
    }
  }

  @ConfigDescription("Sixth Sense also tracks buried treasure and suspicious sand or gravel near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tracking reach at levels 1, 2 and 3, in blocks.", impact = "Higher values track finds farther away but search more chunks.")
    int[] reachByLevel = {16, 32, 48};
    @ConfigDoc(value = "Milliseconds between tracking pulses.", impact = "Higher values search less often.")
    long pulseMillis = 4000L;
  }
}
