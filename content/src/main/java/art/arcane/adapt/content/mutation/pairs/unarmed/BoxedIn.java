package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Unarmed leading Architect, first ability: a mob hurled into a wall is boxed in by blocks from your hotbar, which come
 * back to you when the box falls away.
 */
public final class BoxedIn extends HurlAbility<BoxedIn.Config> {
  private static final int HOTBAR = 9;
  private static final Id AIR = Id.minecraft("air");
  private static final int[][] CELLS = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 1, 0}, {-1, 1, 0},
      {0, 1, 1}, {0, 1, -1}, {0, 2, 0}};

  public BoxedIn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.landed()) {
        return true;
      }
      if (flight.wall() == null) {
        return false;
      }
      fire(player, target, target.location(), false);
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    Loc feet = target.location();
    List<Placed> placed = new ArrayList<>(CELLS.length);
    for (int[] cell : CELLS) {
      BlockRef block = feet.world().blockAt(feet.blockX() + cell[0], feet.blockY() + cell[1], feet.blockZ() + cell[2]);
      if (!block.isAir() || !canBlockPlace(player, block.location())) {
        continue;
      }
      Id type = takeBlock(player);
      if (type == null) {
        break;
      }
      UnarmedFx.flyTo(AdaptApi.platform().host().items().create(type, 1), player.eyeLocation(), block.center());
      block.setType(type, false);
      TemporaryBlocks.hold(block);
      placed.add(new Placed(block, type));
    }
    if (placed.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    AdaptApi.scheduler().runAt(feet, () -> collapse(player, placed), ticks);
    cue(feet, FxCue.of(UnarmedDeclarations.cue("box")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_STONE_PLACE, 1F, 0.8F));
    return Outcome.lasting(target, ticks);
  }

  /** Takes the box down; each block goes back to a living player, or drops where it stood. */
  private void collapse(PlayerRef player, List<Placed> placed) {
    for (Placed block : placed) {
      TemporaryBlocks.release(block.block());
      if (!block.type().equals(block.block().type())) {
        continue;
      }
      block.block().setType(AIR, false);
      ItemRef item = AdaptApi.platform().host().items().create(block.type(), 1);
      if (!player.isOnline() || player.isDead()) {
        drop(block.block(), item);
        continue;
      }
      AtomicBoolean settled = new AtomicBoolean();
      Runnable dropped = () -> {
        if (settled.compareAndSet(false, true)) {
          dropLater(block.block(), item);
        }
      };
      Runnable given = () -> {
        if (settled.compareAndSet(false, true)) {
          give(player, item, block.block());
        }
      };
      if (!AdaptApi.scheduler().runEntity(player, given, dropped)) {
        dropped.run();
        continue;
      }
      UnarmedFx.flyIn(item, block.block().center(), player);
    }
  }

  private static void give(PlayerRef player, ItemRef item, BlockRef site) {
    if (!player.isOnline() || player.isDead()) {
      dropLater(site, item);
      return;
    }
    for (ItemRef rest : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  private static void drop(BlockRef site, ItemRef item) {
    site.world().dropItem(site.center().position(), item);
  }

  private static void dropLater(BlockRef site, ItemRef item) {
    AdaptApi.scheduler().runAt(site.location(), () -> drop(site, item));
  }

  /**
   * Takes one plain block from the player's hotbar; its type, or null when none is left. A block item carrying data
   * the placed block would lose (a filled shulker box, a patterned banner) is never taken.
   */
  private static Id takeBlock(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && item.amount() > 0 && ArchitectBuilds.placedState(item) != null) {
        Id type = item.type();
        item.setAmount(item.amount() - 1);
        inventory.setItem(slot, item.amount() > 0 ? item : AdaptApi.platform().host().items().empty());
        return type;
      }
    }
    return null;
  }

  private record Placed(BlockRef block, Id type) {
  }

  @ConfigDescription("A mob hurled into a wall is boxed in by blocks from your hotbar for a short time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the box holds at levels 1, 2 and 3.", impact = "Higher values keep the mob boxed longer.")
    int[] holdTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Longest a thrown creature is watched for a wall, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
