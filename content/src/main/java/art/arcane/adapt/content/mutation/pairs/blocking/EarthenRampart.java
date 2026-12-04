package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocking leading Excavation, first ability: raising your shield on dirt, sand or gravel heaps up a wall of that
 * ground in front of you. It stops shots for a few seconds, then crumbles to nothing.
 */
public final class EarthenRampart extends WallMoves<EarthenRampart.Config> {
  private static final Id SNOW = Id.minecraft("snow");
  private static final Id SNOW_BLOCK = Id.minecraft("snow_block");

  public EarthenRampart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void unregister() {
    wall.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().standTicksByLevel, level) * 50D, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void raised(PlayerInteractEvent e) {
    InteractAction action = e.action();
    PlayerRef p = e.player();
    if ((action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK)
        && BlockingShields.held(this, p) && getActiveLevel(p) > 0 && ground(p) != null) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    BlockRef ground = ground(p);
    if (ground == null) {
      return Outcome.MISSED;
    }
    Id type = SNOW.equals(ground.type()) ? SNOW_BLOCK : ground.type();
    List<BlockRef> heaped = new ArrayList<>();
    int ticks = byLevel(getConfig().standTicksByLevel, use.level());
    for (BlockRef block : front(p, byLevel(getConfig().widthByLevel, use.level()), byLevel(getConfig().heightByLevel, use.level()), 2)) {
      if (wall.raise(this, p, block, type, ticks)) {
        heaped.add(block);
      }
    }
    if (heaped.isEmpty()) {
      return Outcome.MISSED;
    }
    for (BlockRef block : heaped) {
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (wall.lower(block, type)) {
          cue(block.location().add(0.5D, 0.5D, 0.5D), new FxCue(BlockingDeclarations.CUE_RAMPART_SINK, FxArgs.builder().id("block", type).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
              .particle(Particles.blockCrack(ground.state()), 6, 0, 0.3D, 0.3D, 0.3D, 0.02D));
        }
      }, ticks);
    }
    GuardFx.cue(this, heaped.get(0).location(), BlockingDeclarations.CUE_RAMPART,
        FxArgs.builder().id("block", type).integer("count", heaped.size()).build(), FxPriority.COMBAT, p,
        (FxEmitter emitter) -> emitter.sound(Sounds.BLOCK_GRAVEL_BREAK, 1F, 0.8F));
    return Outcome.INSTANT;
  }

  private static @Nullable BlockRef ground(PlayerRef p) {
    BlockRef below = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    return ExcavationSoftFall.isSoftGround(below.type()) ? below : null;
  }

  @ConfigDescription("Raising your shield on soft ground heaps a short-lived wall of it in front of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    int[] widthByLevel = {2, 3, 3};
    @ConfigDoc(value = "Wall height at levels 1, 2 and 3.", impact = "Higher values stop more.")
    int[] heightByLevel = {1, 2, 2};
    @ConfigDoc(value = "Ticks the wall stands at levels 1, 2 and 3.", impact = "Higher values hold longer.")
    int[] standTicksByLevel = {60, 80, 100};

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
