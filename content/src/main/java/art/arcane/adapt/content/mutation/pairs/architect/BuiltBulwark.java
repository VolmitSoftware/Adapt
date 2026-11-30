package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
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
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Discovery, first ability: blocks you placed nearby harden you like World Armor's ground does, by
 * their hardness, and at the top level standing in a room you built, roof and four walls, gives the full bonus.
 */
public final class BuiltBulwark extends PairAbility<BuiltBulwark.Config> {
  private static final Id ARMOR = Id.minecraft("armor");
  private static final Id KEY = Id.adapt("built-bulwark");
  private static final BlockFace[] WALLS = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final PlacedBlocks placed = new PlacedBlocks(512);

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
    e.player().removeModifier(ARMOR, KEY);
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
    double armor = armor(player, use.level());
    if (armor <= 0D) {
      player.removeModifier(ARMOR, KEY);
      return Outcome.MISSED;
    }
    AttributeMod current = player.modifier(ARMOR, KEY);
    if (current != null && Math.abs(current.amount() - armor) < 0.01D) {
      return Outcome.MISSED;
    }
    player.setTransientModifier(ARMOR, new AttributeMod(KEY, armor, AttributeOperation.ADD_VALUE));
    return Outcome.INSTANT;
  }

  /** Armor from your placements within reach: their hardness, times the level's factor, up to the cap. */
  double armor(PlayerRef player, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    if (level >= 3 && inRoom(player)) {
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

  private boolean inRoom(PlayerRef player) {
    BlockRef head = player.world().blockAt(player.location()).relative(BlockFace.UP);
    if (!roofed(head, player)) {
      return false;
    }
    for (BlockFace side : WALLS) {
      if (!walled(player.world().blockAt(player.location()), side, player)) {
        return false;
      }
    }
    return true;
  }

  private boolean roofed(BlockRef head, PlayerRef player) {
    for (int up = 1; up <= getConfig().roomReach; up++) {
      BlockRef above = head.relative(BlockFace.UP, up);
      if (!above.isAir()) {
        return placed.placedBy(above, player.uuid());
      }
    }
    return false;
  }

  private boolean walled(BlockRef feet, BlockFace side, PlayerRef player) {
    for (int out = 1; out <= getConfig().roomReach; out++) {
      BlockRef wall = feet.relative(side, out);
      if (!wall.isAir()) {
        return placed.placedBy(wall, player.uuid());
      }
    }
    return false;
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
