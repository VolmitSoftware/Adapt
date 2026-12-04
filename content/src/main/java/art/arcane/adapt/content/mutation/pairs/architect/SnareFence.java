package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Architect leading Hunter, second ability: setting a Hunter's Snare with Builder's Wand ready lays a line of them ahead
 * of you from your inventory, one per spot, each armed as if you set it by hand.
 */
public final class SnareFence extends PairAbility<SnareFence.Config> {
  private static final String CHANNEL = "architect/snare_fence";
  private static final Rgb LINE = Rgb.of(0xD8C9A3);
  private static final int TICKS_PER_SNARE = 3;

  public SnareFence(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().snaresByLevel, level), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.clickedBlock() == null
        || !HunterSnareLine.ITEM.is(hand) || getActiveLevel(player) <= 0 || !WandFace.armed(player)) {
      return;
    }
    fire(player, null, e.clickedBlock().center(), false, e.clickedBlock());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef start = context(BlockRef.class);
    PlayerRef player = use.player();
    HunterSnareLine snares = owned(HunterSnareLine.ID, HunterSnareLine.class);
    StalkersTrail trail = owned(StalkersTrail.ID, StalkersTrail.class);
    boolean fused = trail != null && trail.getActiveLevel(player) > 0;
    if (start == null || (snares == null && !fused)) {
      return Outcome.MISSED;
    }
    Vec3 facing = player.location().direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    BlockFace step = Math.abs(facing.x()) >= Math.abs(facing.z())
        ? (facing.x() > 0 ? BlockFace.EAST : BlockFace.WEST) : (facing.z() > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
    int laid = 0;
    int most = byLevel(getConfig().snaresByLevel, use.level());
    if (ArchitectMarks.renders(player)) {
      return staged(player, start, step, most, fused, snares, trail);
    }
    for (int spot = 1; spot <= most * getConfig().spacing && laid < most - 1; spot++) {
      if (spot % getConfig().spacing != 0) {
        continue;
      }
      ItemRef hand = player.inventory().mainHand();
      BlockRef ground = start.relative(step, spot);
      if (!HunterSnareLine.ITEM.is(hand) || hand.amount() <= 1) {
        break;
      }
      if (ground.isAir() || !ground.relative(BlockFace.UP).isPassable()) {
        continue;
      }
      PlayerInteractEvent set = new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, hand, ground,
          BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT);
      if (fused) {
        trail.on(set);
      } else {
        snares.on(set);
      }
      laid++;
    }
    return laid > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Lays the line as a chalk ghost first, then sets each snare along it in order. */
  private Outcome staged(PlayerRef player, BlockRef start, BlockFace step, int most, boolean fused,
                         HunterSnareLine snares, StalkersTrail trail) {
    List<BlockRef> line = new ArrayList<>();
    for (int spot = 1; spot <= most * getConfig().spacing && line.size() < most - 1; spot++) {
      BlockRef ground = start.relative(step, spot);
      if (spot % getConfig().spacing == 0 && !ground.isAir() && ground.relative(BlockFace.UP).isPassable()) {
        line.add(ground);
      }
    }
    ItemRef held = player.inventory().mainHand();
    int affordable = HunterSnareLine.ITEM.is(held) ? Math.max(0, held.amount() - 1) : 0;
    if (line.size() > affordable) {
      line = line.subList(0, affordable);
    }
    if (line.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockRef previous = start;
    for (BlockRef ground : line) {
      ArchitectMarks.stroke(player, CHANNEL, ArchitectMarks.key(ground), previous.center().add(0D, 0.52D, 0D),
          ground.center().add(0D, 0.52D, 0D), LINE, TICKS_PER_SNARE * (line.size() + 2));
      ArchitectMarks.decal(player, CHANNEL, "spot" + ArchitectMarks.key(ground), ground.location().add(0D, 1D, 0D), LINE);
      previous = ground;
    }
    for (int index = 0; index < line.size(); index++) {
      BlockRef ground = line.get(index);
      AdaptApi.scheduler().runEntity(player, () -> {
        MarkPort.current().clearViewerKey(CHANNEL, "spot" + ArchitectMarks.key(ground), player.uuid());
        ItemRef hand = player.inventory().mainHand();
        if (!player.isOnline() || !HunterSnareLine.ITEM.is(hand) || hand.amount() <= 1
            || !ground.relative(BlockFace.UP).isPassable()) {
          return;
        }
        PlayerInteractEvent set = new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, hand,
            ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT);
        if (fused) {
          trail.on(set);
        } else {
          snares.on(set);
        }
      }, (long) TICKS_PER_SNARE * (index + 2));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Setting a snare with Builder's Wand ready lays a line of them ahead of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most snares one line lays, the one you set included, at levels 1, 2 and 3.", impact = "Higher values lay longer fences.")
    int[] snaresByLevel = {3, 5, 8};
    @ConfigDoc(value = "Blocks between snares in a line.", impact = "Higher values spread the line farther.")
    int spacing = 2;
  }
}
