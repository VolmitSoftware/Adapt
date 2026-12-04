package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Hunter leading Rift, first ability: a mob you wound into a blood trail is tagged while the trail lasts; a plain ender
 * pearl you throw pulls it to where the pearl lands.
 */
public final class PearlYank extends PairAbility<PearlYank.Config> {
  private static final int YANK_LINE_TICKS = 12;
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public PearlYank(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || !ENDER_PEARL.equals(e.projectile().type()) || !(e.projectile().shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef prey = HunterKit.nearestTrailed(player);
    if (prey != null) {
      fire(player, null, e.projectile().location(), false, prey);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef prey = context(EntityRef.class);
    Loc landing = use.at();
    double reach = byLevel(getConfig().reachByLevel, use.level());
    if (prey == null || landing == null || !prey.isValid() || !prey.location().sameWorld(landing)
        || prey.location().distanceSquared(use.player().location()) > reach * reach) {
      return Outcome.MISSED;
    }
    MarkPort marks = MarkPort.current();
    if (marks.renders(use.player())) {
      marks.line(HunterFidelity.MARKS, "pearl-yank", use.player(), prey.location().add(0D, 1D, 0D), landing,
          MarkStyle.outline(new Rgb(140, 60, 200)), YANK_LINE_TICKS);
    }
    cue(prey.location(), FxCue.of(HunterFidelity.CUE_PEARL_SNARE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 12, 0.4D));
    prey.teleport(landing.withRotation(prey.location().yaw(), prey.location().pitch()), TeleportCause.PLUGIN);
    cue(landing, FxCue.of(HunterPairCues.PEARL_ARRIVE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> {
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A plain ender pearl you throw pulls the nearest mob on your blood trail to where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest trailed mob the pearl pulls at levels 1, 2 and 3, in blocks.", impact = "Higher values yank prey from farther away.")
    double[] reachByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
