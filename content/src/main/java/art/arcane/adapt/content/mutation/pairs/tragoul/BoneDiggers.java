package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Pickaxe, first ability: when you mine stone, deepslate or ore, your servants nearby each break a
 * block of it beside yours at your pickaxe's tier, every few seconds. Ore they break drops into your inventory.
 */
public final class BoneDiggers extends PairAbility<BoneDiggers.Config> {
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final Id AIR = Id.minecraft("air");
  private static final int STAGE_TICKS = 10;

  private final Map<UUID, Long> rested = new ConcurrentHashMap<>();

  public BoneDiggers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().restMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !rock(e.block().type()) || !pickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent dig = context(BlockBreakEvent.class);
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (dig == null || pack == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef tool = player.inventory().mainHand();
    BlockRef struck = dig.block();
    long now = System.currentTimeMillis();
    long rest = byLevel(getConfig().restMillisByLevel, use.level());
    double reach = getConfig().servantReach;
    List<BlockRef> claimed = new ArrayList<>();
    for (MobRef servant : pack.servants(player.uuid())) {
      if (claimed.size() >= getConfig().maxServants) {
        break;
      }
      Long free = rested.get(servant.uuid());
      if (!servant.isValid() || (free != null && free > now) || !servant.location().sameWorld(struck.location())
          || servant.location().distanceSquared(struck.location()) > reach * reach) {
        continue;
      }
      BlockRef next = neighbor(player, tool, struck, claimed);
      if (next == null) {
        break;
      }
      claimed.add(next);
      rested.put(servant.uuid(), now + rest);
      dig(player, servant, tool, next);
    }
    if (rested.size() > 256) {
      rested.values().removeIf((Long until) -> until <= now);
    }
    return claimed.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  private void dig(PlayerRef player, MobRef servant, ItemRef tool, BlockRef block) {
    boolean ore = PickaxeVein.isOre(block.type());
    List<ItemRef> drops = block.drops(tool, player);
    servant.lookAt(block.center());
    servant.swingHand(Hand.MAIN_HAND);
    BreakWavePort waves = BreakWavePort.current();
    if (waves.available() && waves.start(player, List.of(block), new BreakWaveSpec(1, STAGE_TICKS,
        (BlockRef staged) -> breakDug(player, staged, ore, drops), null))) {
      return;
    }
    breakDug(player, block, ore, drops);
  }

  /** Breaks the block; ore flies into the player's inventory, anything else drops where it stood. */
  private void breakDug(PlayerRef player, BlockRef block, boolean ore, List<ItemRef> drops) {
    block.setType(AIR, true);
    for (ItemRef drop : drops) {
      if (ore) {
        TragoulCues.flyIn(drop, block.center(), player);
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItemNaturally(player.location().position(), left);
        }
      } else {
        block.world().dropItemNaturally(block.center().position(), drop);
      }
    }
    TragoulCues.play(this, block.center(), TragOulDeclarations.CUE_BONE_DIG, FxArgs.EMPTY, FxPriority.AMBIENT, player,
        (FxEmitter fx) -> fx
            .burst(Particles.WHITE_ASH, 6, 0.3D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 0.9F));
  }

  /** A rock block beside {@code struck} the player's pickaxe could mine and drop, not yet claimed. */
  private @Nullable BlockRef neighbor(PlayerRef player, ItemRef tool, BlockRef struck, List<BlockRef> claimed) {
    for (BlockFace face : FACES) {
      BlockRef block = struck.relative(face);
      if (rock(block.type()) && !Mutations.farmed(block) && !contains(claimed, block)
          && block.isPreferredTool(tool) && !block.drops(tool, player).isEmpty()
          && canBlockBreak(player, block.location())) {
        return block;
      }
    }
    return null;
  }

  private static boolean contains(List<BlockRef> blocks, BlockRef block) {
    for (BlockRef other : blocks) {
      if (other.pos().equals(block.pos())) {
        return true;
      }
    }
    return false;
  }

  private static boolean rock(Id type) {
    String path = type.path();
    return type.isMinecraft() && (path.equals("stone") || path.equals("deepslate") || path.equals("cobbled_deepslate")
        || path.equals("tuff") || path.equals("granite") || path.equals("diorite") || path.equals("andesite")
        || PickaxeVein.isOre(type));
  }

  private static boolean pickaxe(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_pickaxe");
  }

  @ConfigDescription("Servants near you each break a rock block beside the one you mine; ore they break drops to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time each servant rests between two blocks, in milliseconds, at levels 1, 2 and 3.", impact = "Lower values make servants dig faster.")
    long[] restMillisByLevel = {3000L, 2000L, 1000L};
    @ConfigDoc(value = "Blocks from the mined block a servant may be to help.", impact = "Higher values let servants help from further off.")
    double servantReach = 8D;
    @ConfigDoc(value = "Most servants that dig beside one block you mine.", impact = "Lower values cap the extra blocks per break.")
    int maxServants = 3;
  }
}
