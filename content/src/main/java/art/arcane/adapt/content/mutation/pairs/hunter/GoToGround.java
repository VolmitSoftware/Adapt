package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.world.TemporaryBlocks;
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
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Excavation, first ability: a hit you take on dirt, sand or gravel sinks you two blocks into the
 * earth, which closes over you for a moment. Mobs lose you, and Blood Frenzy's regeneration runs faster while you are
 * under.
 */
public final class GoToGround extends PairAbility<GoToGround.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final long CLOSE_DELAY_TICKS = 6L;
  private final Map<UUID, Pit> pits = playerState();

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
        || !canBlockBreak(player, lower.location()) || !canBlockPlace(player, feet.location())
        || pits.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    Loc surface = player.location();
    Pit pit = new Pit(surface, feet, upper, lower, upperType, lowerType);
    int ticks = byLevel(getConfig().underTicksByLevel, use.level());
    pits.put(player.uuid(), pit);
    TemporaryBlocks.hold(feet);
    if (drop(player, pit)) {
      shakeOff(player);
      HunterKit.boost(player, HunterKit.REGENERATION, 1, 1D, 0);
      restoreLater(player, pit, ticks);
      return Outcome.INSTANT;
    }
    upper.setType(AIR, false);
    lower.setType(AIR, false);
    feet.setType(upperType, false);
    player.teleport(surface.add(0D, -2D, 0D), TeleportCause.PLUGIN);
    shakeOff(player);
    HunterKit.boost(player, HunterKit.REGENERATION, 1, 1D, 0);
    cue(surface, FxCue.of(HunterPairCues.GO_TO_GROUND), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.POOF, 8, 0.4D));
    restoreLater(player, pit, ticks);
    return Outcome.INSTANT;
  }

  /**
   * Opens the ground under the player as a fast staged break so they drop the two blocks on their own fall, then
   * closes it over their head once they are down. False where staged breaks do not exist.
   */
  private boolean drop(PlayerRef player, Pit pit) {
    BreakWavePort waves = BreakWavePort.current();
    return waves.available() && waves.start(player, List.of(pit.upper(), pit.lower()), new BreakWaveSpec(2, 0,
        (BlockRef block) -> block.setType(AIR, false),
        () -> AdaptApi.scheduler().runAt(pit.feet().location(), () -> {
          if (pits.get(player.uuid()) == pit && pit.feet().isAir()) {
            pit.feet().setType(pit.upperType(), false);
          }
        }, CLOSE_DELAY_TICKS)));
  }

  /**
   * Closes the pit and lets the player up once their time under ends, unless a quit or death already closed it; only
   * a player still in the pit is moved.
   */
  private void restoreLater(PlayerRef player, Pit pit, int ticks) {
    AdaptApi.scheduler().runAt(pit.surface(), () -> {
      if (!pits.remove(player.uuid(), pit)) {
        return;
      }
      pit.close();
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && !player.isDead() && pit.holds(player)) {
          player.teleport(pit.surface(), TeleportCause.PLUGIN);
        }
      });
    }, ticks);
  }

  /** A player who leaves while under is put back on the surface before they are saved, then the ground closes. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    Pit pit = pits.remove(player.uuid());
    if (pit == null) {
      return;
    }
    if (pit.holds(player)) {
      player.teleport(pit.surface(), TeleportCause.PLUGIN);
    }
    pit.close();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Pit pit = pits.remove(e.player().uuid());
    if (pit != null) {
      pit.close();
    }
  }

  /** The earth over the pit is held up by the ability, not mined: breaking it would give a block the restore puts back. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    for (Pit pit : pits.values()) {
      if (pit.lid(e.block())) {
        e.setCancelled(true);
        return;
      }
    }
  }

  private void shakeOff(PlayerRef player) {
    double radius = getConfig().shakeRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          LoseTarget.drop(mob);
        }
      }
    }
  }

  private record Pit(Loc surface, BlockRef feet, BlockRef upper, BlockRef lower, Id upperType, Id lowerType) {
    /** Takes the lid off and puts the two dug blocks back where they are still open. */
    void close() {
      TemporaryBlocks.release(feet);
      if (upperType.equals(feet.type())) {
        feet.setType(AIR, false);
      }
      if (upper.isAir()) {
        upper.setType(upperType, false);
      }
      if (lower.isAir()) {
        lower.setType(lowerType, false);
      }
    }

    boolean lid(BlockRef block) {
      return block.world().uid().equals(feet.world().uid()) && block.pos().equals(feet.pos());
    }

    boolean holds(PlayerRef player) {
      Loc at = player.location();
      if (at.world() == null || !at.world().uid().equals(feet.world().uid())) {
        return false;
      }
      BlockPos cell = at.blockPos();
      return cell.x() == feet.x() && cell.z() == feet.z() && cell.y() >= lower.y() && cell.y() <= feet.y();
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
