package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Excavation leading Rift, second ability: a clod that hits a mob blinks it back to the hole the clod came out of. */
public final class SinkholeClod extends PairAbility<SinkholeClod.Config> {
  private final Map<UUID, Loc> holes = new ConcurrentHashMap<>();

  public SinkholeClod(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (Digging.shovelDig(e) && getActiveLevel(e.player()) > 0) {
      holes.put(e.player().uuid(), e.block().location().add(0.5D, 0D, 0.5D));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    holes.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc hole = holes.get(use.player().uuid());
    if (hole == null || use.target() == null || !hole.sameWorld(use.target().location())
        || hole.distance(use.target().location()) > byLevel(getConfig().reachByLevel, use.level())
        || !hole.world().blockAt(hole).isPassable()) {
      return Outcome.MISSED;
    }
    Loc from = use.target().location();
    use.target().teleport(hole.withRotation(from.yaw(), from.pitch()), TeleportCause.PLUGIN);
    ExcavationFidelity.cue(this, hole, "sinkhole", FxArgs.builder().flag("rise", true).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
        });
    ExcavationFidelity.cue(this, from, "sinkhole", FxArgs.builder().flag("rise", false).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.PORTAL, 16, 0, 1.5D, 0, 0.4D, 0.2D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A clod hit blinks the mob back into the hole the clod was dug from.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a mob may be from the hole to be pulled in at levels 1, 2 and 3, in blocks.", impact = "Higher values pull mobs from farther away.")
    double[] reachByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
