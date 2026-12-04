package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Architect, second ability: a Pinning Shot hit on a creature standing against a block you placed nails
 * it to the wall, unable to move at all for a moment.
 */
public final class NailedDown extends PairAbility<NailedDown.Config> {
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
  private static final int TARGET_LIMIT = 256;
  private final PlacedBlocks placed = new PlacedBlocks(1024);
  private final Map<UUID, Long> nailed = new ConcurrentHashMap<>();

  public NailedDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
    requires(RangedPinningShot.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().perTargetTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.placed(e.player().uuid(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      placed.broken(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (ArrowShots.pinned(target) && againstOwnBlock(player, target)) {
        fire(player, target, target.location(), false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    Long last = nailed.get(target.uuid());
    if (last != null && now - last < byLevel(getConfig().perTargetTicksByLevel, use.level())) {
      return Outcome.MISSED;
    }
    if (nailed.size() > TARGET_LIMIT) {
      nailed.values().removeIf((Long at) -> now - at > 400L);
    }
    nailed.put(target.uuid(), now);
    int ticks = byLevel(getConfig().rootTicksByLevel, use.level());
    if (HoldPort.current().available() && nail(target, ticks)) {
      ArrowShots.layer(target, RangedFidelity.LAYER_LODGED_ARROW, 1, ticks);
      cue(target, FxCue.of(RangedPairCues.NAILED_DOWN), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.3D));
      return Outcome.INSTANT;
    }
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "nailed", Attributes.MOVEMENT_SPEED, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    target.setVelocity(Vec3.ZERO);
    cue(target, FxCue.of(RangedPairCues.NAILED_DOWN), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.3D));
    return Outcome.INSTANT;
  }

  /** Mounts the creature on a hold anchor fixed where it stands against the block, for {@code ticks}. */
  private static boolean nail(LivingRef target, int ticks) {
    HoldSpec spec = HoldSpec.builder(Double.MAX_VALUE).breakFree(HoldSpec.BreakFree.NEVER).maxTicks(ticks).build();
    return HoldPort.current().beginFixed(target, target.location(), spec).isPresent();
  }

  private boolean againstOwnBlock(PlayerRef player, LivingRef target) {
    BlockRef feet = target.world().blockAt(target.location());
    for (BlockFace side : SIDES) {
      if (placed.placedBy(player.uuid(), feet.relative(side)) || placed.placedBy(player.uuid(), feet.relative(side).relative(BlockFace.UP))) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("A Pinning Shot hit on a creature against a block you placed nails it in place for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks a nailed creature cannot move at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Ticks before the same creature can be nailed again at levels 1, 2 and 3.", impact = "Lower values nail the same creature more often.")
    int[] perTargetTicksByLevel = {200, 160, 120};
  }
}
