package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Hunter leading Excavation, first ability: a hit you take on dirt, sand or gravel sinks you two blocks into the
 * earth, which closes over you for a moment. Mobs lose you, and Blood Frenzy's regeneration runs faster while you are
 * under.
 */
public final class GoToGround extends PairAbility<GoToGround.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final long CLOSE_DELAY_TICKS = 6L;

  public GoToGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().underTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && player.health() - e.finalDamage() > 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef upper = feet.relative(BlockFace.DOWN);
    BlockRef lower = upper.relative(BlockFace.DOWN);
    Id upperType = upper.type();
    Id lowerType = lower.type();
    if (!feet.isAir() || !ExcavationSoftFall.isSoftGround(upperType) || !ExcavationSoftFall.isSoftGround(lowerType)
        || !lower.relative(BlockFace.DOWN).isSolid() || !canBlockBreak(player, upper.location())
        || !canBlockBreak(player, lower.location()) || !canBlockPlace(player, feet.location())) {
      return Outcome.MISSED;
    }
    Loc surface = player.location();
    if (drop(player, feet, upper, lower, upperType)) {
      shakeOff(player);
      HunterKit.boost(player, HunterKit.REGENERATION, 1, 1D, 0);
      restoreLater(player, surface, feet, upper, lower, upperType, lowerType, byLevel(getConfig().underTicksByLevel, use.level()));
      return Outcome.INSTANT;
    }
    upper.setType(AIR, false);
    lower.setType(AIR, false);
    feet.setType(upperType, false);
    player.teleport(surface.add(0D, -2D, 0D), TeleportCause.PLUGIN);
    shakeOff(player);
    HunterKit.boost(player, HunterKit.REGENERATION, 1, 1D, 0);
    cue(surface, FxCue.of(HunterPairCues.GO_TO_GROUND), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.POOF, 8, 0.4D));
    AdaptApi.scheduler().runAt(surface, () -> {
      if (upperType.equals(feet.type())) {
        feet.setType(AIR, false);
      }
      if (upper.isAir()) {
        upper.setType(upperType, false);
      }
      if (lower.isAir()) {
        lower.setType(lowerType, false);
      }
      AdaptApi.scheduler().runEntity(player, () -> player.teleport(surface, TeleportCause.PLUGIN));
    }, byLevel(getConfig().underTicksByLevel, use.level()));
    return Outcome.INSTANT;
  }

  /**
   * Opens the ground under the player as a fast staged break so they drop the two blocks on their own fall, then
   * closes it over their head once they are down. False where staged breaks do not exist.
   */
  private boolean drop(PlayerRef player, BlockRef feet, BlockRef upper, BlockRef lower, Id upperType) {
    BreakWavePort waves = BreakWavePort.current();
    return waves.available() && waves.start(player, List.of(upper, lower), new BreakWaveSpec(2, 0,
        (BlockRef block) -> block.setType(AIR, false),
        () -> AdaptApi.scheduler().runAt(feet.location(), () -> {
          if (feet.isAir()) {
            feet.setType(upperType, false);
          }
        }, CLOSE_DELAY_TICKS)));
  }

  private void restoreLater(PlayerRef player, Loc surface, BlockRef feet, BlockRef upper, BlockRef lower, Id upperType,
                            Id lowerType, int ticks) {
    AdaptApi.scheduler().runAt(surface, () -> {
      if (upperType.equals(feet.type())) {
        feet.setType(AIR, false);
      }
      if (upper.isAir()) {
        upper.setType(upperType, false);
      }
      if (lower.isAir()) {
        lower.setType(lowerType, false);
      }
      AdaptApi.scheduler().runEntity(player, () -> player.teleport(surface, TeleportCause.PLUGIN));
    }, ticks);
  }

  private void shakeOff(PlayerRef player) {
    double radius = getConfig().shakeRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
        }
      }
    }
  }

  @ConfigDescription("A hit on soft ground sinks you two blocks under for a moment; mobs lose you and regeneration quickens.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay under at levels 1, 2 and 3, in ticks.", impact = "Higher values hide you longer.")
    int[] underTicksByLevel = {40, 60, 60};
    @ConfigDoc(value = "How far around you hunting mobs lose you, in blocks.", impact = "Higher values shake off mobs farther away.")
    double shakeRadius = 24D;

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 20_000L, 15_000L};
    }
  }
}
