package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Nether, second ability: Brickbat throws of magma blocks set what they hit alight, and netherrack
 * lights a small fire where it lands.
 */
public final class MagmaBrick extends PairAbility<MagmaBrick.Config> {
  private static final Id MAGMA = Id.minecraft("magma_block");
  private static final Id NETHERRACK = Id.minecraft("netherrack");

  public MagmaBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_bricks"));
    BrickbatHits.onModded(Id.adapt("architect/magma_brick"), this::seen);
    BrickbatHits.onLaunch(Id.adapt("architect/magma_brick"), this::launched);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && (MAGMA.equals(hit.block()) || NETHERRACK.equals(hit.block())) && getActiveLevel(hit.thrower()) > 0) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, hit);
    }
  }

  private void launched(BrickbatHits.Launch launch) {
    if ((MAGMA.equals(launch.block()) || NETHERRACK.equals(launch.block())) && getActiveLevel(launch.thrower()) > 0) {
      Fx.attach(this, launch.flying(), FxCue.of(ArchitectDeclarations.Cues.BRICK_EMBERS), FxKind.AESTHETIC, launch.thrower());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrickbatHits.Throw hit = context(BrickbatHits.Throw.class);
    PlayerRef player = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().burnMillisByLevel, use.level()) / 50L);
    if (MAGMA.equals(hit.block()) && hit.target() != null && canDamageTarget(player, hit.target())) {
      hit.target().setFireTicks(Math.max(hit.target().fireTicks(), ticks));
      cue(hit.target().location().add(0D, 1D, 0D), FxCue.of(ArchitectDeclarations.Cues.EMBER_TRAIL), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 8, 0.3D));
      return Outcome.INSTANT;
    }
    if (NETHERRACK.equals(hit.block())) {
      BlockRef spot = hit.impact().world().blockAt(hit.impact());
      if (spot.isAir() && !spot.relative(BlockFace.DOWN).isAir()
          && canBlockPlace(player, spot.location()) && ProtectionProbes.attemptBlockPlaceProbe(player, spot)) {
        spot.setType(Id.minecraft("fire"), true);
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Thrown magma sets its target alight and thrown netherrack lights a fire where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a magma hit burns at levels 1, 2 and 3, in milliseconds.", impact = "Higher values burn targets longer.")
    long[] burnMillisByLevel = {2_000L, 3_000L, 4_000L};
  }
}
