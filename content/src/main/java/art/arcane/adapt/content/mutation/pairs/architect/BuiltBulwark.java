package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Discovery, first ability: blocks you placed nearby harden you like World Armor's ground does, by
 * their hardness, and at the top level standing in a room you built, roof and four walls, gives the full bonus.
 */
public final class BuiltBulwark extends PairAbility<BuiltBulwark.Config> {
  private static final Id ARMOR = Id.minecraft("armor");
  private static final String SLOT = "built-bulwark";
  private static final BlockFace[] WALLS = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private static final String CHANNEL = "architect/built_bulwark";
  private static final Rgb TRACE = Rgb.of(0xC9D6E3);
  private static final int TRACE_TICKS = 30;
  private final PlacedBlocks placed = new PlacedBlocks(512);
  private final Set<UUID> roomed = ConcurrentHashMap.newKeySet();

  public BuiltBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hardnessByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
    roomed.remove(e.player().uuid());
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<BlockRef> room = use.level() >= 3 ? room(player) : null;
    if (room == null) {
      roomed.remove(player.uuid());
    } else if (roomed.add(player.uuid())) {
      for (BlockRef wall : room) {
        ArchitectMarks.block(player, CHANNEL, wall, TRACE, TRACE_TICKS);
      }
    }
    double armor = room != null ? getConfig().maxArmor : armor(player, use.level());
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (armor <= 0D) {
      attributes.remove(player, getId().toString(), SLOT, ARMOR);
      return Outcome.MISSED;
    }
    AttributeMod current = player.modifier(ARMOR, attributes.modifierKey(getId().toString(), SLOT));
    if (current != null && Math.abs(current.amount() - armor) < 0.01D) {
      return Outcome.MISSED;
    }
    attributes.apply(player, getId().toString(), SLOT, ARMOR, armor, AttributeOperation.ADD_VALUE);
    return Outcome.INSTANT;
  }

  /** Armor from your placements within reach: their hardness, times the level's factor, up to the cap. */
  double armor(PlayerRef player, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    if (level >= 3 && room(player) != null) {
      return getConfig().maxArmor;
    }
    double total = 0D;
    List<BlockRef> recent = placed.recent(player.uuid(), Long.MAX_VALUE);
    for (BlockRef block : recent) {
      if (block.world().equals(player.world()) && block.center().distanceSquared(player.location()) <= radius * radius) {
        total += Math.max(0D, Math.min(50D, block.hardness())) * getConfig().armorPerHardness;
      }
    }
    return Math.min(getConfig().maxArmor, total * byLevel(getConfig().hardnessByLevel, level));
  }

  /** The roof and four wall blocks of a room you built around you, or null when you are not in one. */
  private List<BlockRef> room(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    List<BlockRef> found = new ArrayList<>(WALLS.length + 1);
    BlockRef roof = bound(feet.relative(BlockFace.UP), BlockFace.UP, player);
    if (roof == null) {
      return null;
    }
    found.add(roof);
    for (BlockFace side : WALLS) {
      BlockRef wall = bound(feet, side, player);
      if (wall == null) {
        return null;
      }
      found.add(wall);
    }
    return found;
  }

  private BlockRef bound(BlockRef from, BlockFace side, PlayerRef player) {
    for (int out = 1; out <= getConfig().roomReach; out++) {
      BlockRef next = from.relative(side, out);
      if (!next.isAir()) {
        return placed.placedBy(next, player.uuid()) ? next : null;
      }
    }
    return null;
  }

  @ConfigDescription("Your placed blocks nearby give armor by their hardness, and a room you built gives the most.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much harder your blocks count at levels 1, 2 and 3.", impact = "Higher values give more armor per block.")
    double[] hardnessByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Reach in blocks for counting your blocks at levels 1, 2 and 3.", impact = "Higher values count blocks farther away.")
    double[] radiusByLevel = {6D, 7D, 8D};
    @ConfigDoc(value = "Armor each point of block hardness gives before the level factor.", impact = "Higher values give more armor.")
    double armorPerHardness = 0.05D;
    @ConfigDoc(value = "Most armor this gives, also the room bonus.", impact = "Higher values allow more armor.")
    double maxArmor = 6D;
    @ConfigDoc(value = "How far a wall or roof may be from you to make a room, in blocks.", impact = "Higher values count bigger rooms.")
    int roomReach = 6;
  }
}
