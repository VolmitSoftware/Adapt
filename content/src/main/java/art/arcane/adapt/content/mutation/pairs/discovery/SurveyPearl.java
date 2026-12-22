package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** Discovery leading Rift, second ability: an ender pearl you throw maps where it lands: chests and spawners there glow. */
public final class SurveyPearl extends PairAbility<SurveyPearl.Config> {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final Id FRAME_FILL = Id.minecraft("block.end_portal_frame.fill");

  public SurveyPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (PEARL.equals(pearl.type()) && pearl.shooter() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      fire(player, null, pearl.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc landing = use.at();
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int reach = reach(use.level());
    List<BlockRef> found = KeenEyeFinds.around(landing, reach, getConfig().maxOutlines, KeenEyeScan::isTarget);
    cue(landing, new FxCue(DiscoveryDeclarations.CUE_GROUND_RIPPLE, FxArgs.builder().number("radius", reach).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.ring(Particles.PORTAL, reach * 0.5D, 12, 0.1D));
    if (!found.isEmpty()) {
      Fx.now(this, landing, FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player).sound(FRAME_FILL, 0.4F, 1.3F);
    }
    for (BlockRef block : found) {
      KeenEyeScan.glimmer(this, player, block,
          KeenEyeScan.isSpawner(block.type()) ? DiscoveryKeenEye.SPAWNER_COLOR : DiscoveryKeenEye.CHEST_COLOR, getConfig().glowTicks);
    }
    return found.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("An ender pearl you throw makes chests and spawners near its landing glow for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach around the landing at levels 1, 2 and 3, in blocks.", impact = "Higher values map more around the landing.")
    int[] reachByLevel = {10, 14, 18};
    @ConfigDoc(value = "How long the glow lasts, in ticks.", impact = "Higher values keep the glow up longer.")
    int glowTicks = 100;
    @ConfigDoc(value = "Most blocks outlined per landing.", impact = "Lower values send fewer outlines.")
    int maxOutlines = 12;
  }
}
