package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Architect leading Agility, third ability: a Slipstream Slide into blocks you placed breaks them as Mason's Eraser
 * does, straight back into your inventory, as you pass through.
 */
public final class DemolitionSlide extends PairAbility<DemolitionSlide.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(512);

  public DemolitionSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (placed.isEmpty() || !player.isSneaking() || !player.isOnGround() || getActiveLevel(player) <= 0
        || speed(player) < getConfig().slideSpeed) {
      return;
    }
    AgilitySlipstreamSlide slide = owned(AgilitySlipstreamSlide.ID, AgilitySlipstreamSlide.class);
    if (slide != null && Parents.level(slide, player) > 0 && !ahead(player, 1).isEmpty()) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int broken = 0;
    for (BlockRef block : ahead(player, byLevel(getConfig().blocksByLevel, use.level()))) {
      if (!canBlockBreak(player, block.location())) {
        continue;
      }
      Id type = block.type();
      placed.forget(block);
      block.setType(Id.minecraft("air"), true);
      Erasing.giveBack(player, type, block);
      broken++;
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CLOUD, 10, 0.5D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F);
    return Outcome.INSTANT;
  }

  /** Your recent placements in the slide's path, feet and head height, up to {@code most}, nearest first. */
  private List<BlockRef> ahead(PlayerRef player, int most) {
    List<BlockRef> found = new ArrayList<>();
    Vec3 direction = player.movement().withY(0D);
    if (direction.lengthSquared() < 1.0E-6D) {
      return found;
    }
    Vec3 step = direction.normalize();
    long window = getConfig().windowMillis;
    for (int distance = 1; distance <= getConfig().reach && found.size() < most; distance++) {
      BlockRef feet = player.world().blockAt(player.location().add(step.x() * distance, 0.2D, step.z() * distance));
      for (BlockRef block : new BlockRef[]{feet, feet.relative(BlockFace.UP)}) {
        if (found.size() < most && !found.contains(block) && placed.placedBy(block, player.uuid(), window)) {
          found.add(block);
        }
      }
    }
    return found;
  }

  private static double speed(PlayerRef player) {
    Vec3 movement = player.movement().withY(0D);
    return Math.sqrt(movement.lengthSquared());
  }

  @ConfigDescription("A Slipstream Slide into your own recent blocks breaks them back into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one slide breaks at levels 1, 2 and 3.", impact = "Higher values take down bigger walls in one slide.")
    int[] blocksByLevel = {3, 6, 10};
    @ConfigDoc(value = "How long a placed block can be slid through, in milliseconds.", impact = "Higher values let older builds come down.")
    long windowMillis = 300_000L;
    @ConfigDoc(value = "Blocks ahead of you the slide looks for your blocks.", impact = "Higher values break blocks farther ahead.")
    int reach = 3;
    @ConfigDoc(value = "Least ground speed in blocks per tick that counts as a slide.", impact = "Higher values need a faster slide.")
    double slideSpeed = 0.35D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
