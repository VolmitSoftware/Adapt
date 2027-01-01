package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Discovery leading Pickaxe, first ability: Keen Eye's forward view outlines ore near you, one ore family for each
 * amount of that ore you have mined.
 */
public final class ProspectorsEye extends PassiveSurvey<ProspectorsEye.Config> {
  private static final String MINED = "discovery.pairs.prospectors-eye.mined.";
  private static final Rgb ORE = new Rgb(230, 230, 230);

  private final Cooldowns pulses = cooldowns();

  public ProspectorsEye(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ore"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
    statLore(v, perFamily(level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
      }
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    String family = OreFamilies.ofBlock(e.block().state());
    PlayerRef player = e.player();
    if (family != null && getActiveLevel(player) > 0 && !Mutations.farmed(e.block())) {
      PlayerProfile data = getPlayer(player);
      if (data != null) {
        data.addStat(MINED + family, 1);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.clear(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    PlayerProfile data = getPlayer(player);
    if (data == null) {
      return null;
    }
    int needed = perFamily(level);
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    List<BlockRef> ores = KeenEyeFinds.blocksAround(eye, reach(level), getConfig().maxOutlines * 4, (Id type) -> {
      String family = type.path().replace("deepslate_", "");
      return (type.path().endsWith("_ore") || family.equals("ancient_debris")) && data.stat(MINED + family) >= needed;
    });
    int shown = 0;
    String first = null;
    for (BlockRef ore : ores) {
      Vec3 to = new Vec3((ore.x() + 0.5D) - eye.x(), (ore.y() + 0.5D) - eye.y(), (ore.z() + 0.5D) - eye.z());
      if (shown >= getConfig().maxOutlines || to.lengthSquared() < 1.0E-4D || to.normalize().dot(look) < getConfig().viewConeCos) {
        continue;
      }
      KeenEyeScan.glimmer(this, player, ore, ORE, (int) (getConfig().pulseMillis / 50L) + 10);
      first = first == null ? ore.pos().toString() : first;
      shown++;
    }
    return first == null ? null : shown + "@" + first;
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  int perFamily(int level) {
    return Math.max(1, byLevel(getConfig().minedPerFamilyByLevel, level));
  }

  @ConfigDescription("Keen Eye's forward view outlines ores of each kind you have mined enough of.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the ore outlines at levels 1, 2 and 3, in blocks.", impact = "Higher values outline ore farther away but scan more blocks.")
    int[] reachByLevel = {4, 6, 8};
    @ConfigDoc(value = "Ore of one kind you must have mined to see that kind, at levels 1, 2 and 3.", impact = "Lower values unlock ore kinds sooner.")
    int[] minedPerFamilyByLevel = {48, 24, 12};
    @ConfigDoc(value = "Narrowest view alignment (cosine) that still outlines an ore.", impact = "Higher values only outline ore you look straight at.")
    double viewConeCos = 0.5D;
    @ConfigDoc(value = "Most ores outlined per pulse.", impact = "Lower values send fewer outlines.")
    int maxOutlines = 10;
    @ConfigDoc(value = "Milliseconds between scans.", impact = "Higher values scan less often.")
    long pulseMillis = 1500L;
  }
}
