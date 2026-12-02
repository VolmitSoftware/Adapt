package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Discovery, third ability: World Armor counts the logs and leaves around you as hard ground, so a thick
 * forest gives armor. The sample is a bounded cube read at most once per interval per player.
 */
public final class ForestArmor extends PairAbility<ForestArmor.Config> {
  private static final String SLOT = "forest";
  private final Map<UUID, Long> sampledAt = new ConcurrentHashMap<>();
  private final Map<UUID, Double> applied = new ConcurrentHashMap<>();

  public ForestArmor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxArmorByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Long last = sampledAt.get(player.uuid());
    if (e.to() == null || (last != null && now - last < getConfig().intervalMillis)) {
      return;
    }
    sampledAt.put(player.uuid(), now);
    if (getActiveLevel(player) <= 0) {
      clear(player);
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sampledAt.remove(e.player().uuid());
    applied.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double armor = Math.min(byLevel(getConfig().maxArmorByLevel, use.level()),
        trees(player.location()) * getConfig().armorPerBlock);
    Double before = applied.get(player.uuid());
    if (armor <= 0D) {
      clear(player);
      return Outcome.MISSED;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE, getConfig().intervalMillis / 50L * 3L);
    applied.put(player.uuid(), armor);
    if (before == null) {
      AxesKit.cue(this, player, AxesDeclarations.CUE_FOREST_SHIMMER, FxArgs.EMPTY, FxPriority.GAMEPLAY, player, () -> {
      });
    }
    return before == null ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Logs and leaves in the cube around {@code at}, reading every other block. */
  int trees(Loc at) {
    WorldRef world = at.world();
    int reach = Math.max(1, getConfig().reach);
    int count = 0;
    for (int x = -reach; x <= reach; x += 2) {
      for (int z = -reach; z <= reach; z += 2) {
        int bx = at.blockX() + x;
        int bz = at.blockZ() + z;
        if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
          continue;
        }
        for (int y = -1; y <= reach + 2; y += 2) {
          Id type = world.blockAt(bx, at.blockY() + y, bz).type();
          if (ItemKinds.isLog(type) || ItemKinds.isLeaves(type)) {
            count++;
          }
        }
      }
    }
    return count;
  }

  private void clear(PlayerRef player) {
    if (applied.remove(player.uuid()) != null) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ARMOR);
    }
  }

  @ConfigDescription("Logs and leaves around you count as hard ground for World Armor, so a thick forest gives armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most armor from nearby trees at levels 1, 2 and 3.", impact = "Higher values make forests safer.")
    double[] maxArmorByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Armor each sampled log or leaf block adds.", impact = "Higher values need fewer trees for full armor.")
    double armorPerBlock = 0.25D;
    @ConfigDoc(value = "Blocks around you sampled in each direction.", impact = "Higher values notice trees farther off, at more cost.")
    int reach = 4;
    @ConfigDoc(value = "Milliseconds between samples for one player.", impact = "Lower values follow you faster, at more cost.")
    long intervalMillis = 2_000L;
  }
}
