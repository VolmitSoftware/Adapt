package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Brewing leading Pickaxe, second ability: a harmful splash brew of yours that hits stone, deepslate or ore eats
 * through it, breaking blocks there at the tier of the best pickaxe in your hotbar, and ore drops as if mined.
 */
public final class AcidFlask extends PairAbility<AcidFlask.Config> {
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final int HOTBAR = 9;

  public AcidFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = e.hitBlock();
    if (hit == null || !Potions.Type.SPLASH.material().equals(e.projectile().item().type()) || !rock(hit.type())
        || !Brews.anyHarmful(Brews.effects(e.projectile().item()))) {
      return;
    }
    PlayerRef thrower = Brews.brewerThrew(e.projectile(), e.projectile().item());
    if (thrower != null && getActiveLevel(thrower) > 0 && pickaxe(thrower) != null) {
      fire(thrower, null, hit.center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    ItemRef pickaxe = pickaxe(player);
    if (e == null || e.hitBlock() == null || pickaxe == null) {
      return Outcome.MISSED;
    }
    int limit = byLevel(getConfig().blocksByLevel, use.level());
    Deque<BlockRef> queue = new ArrayDeque<>();
    Set<BlockRef> seen = new HashSet<>();
    queue.add(e.hitBlock());
    seen.add(e.hitBlock());
    int eaten = 0;
    while (!queue.isEmpty() && eaten < limit) {
      BlockRef block = queue.poll();
      if (!rock(block.type()) || !block.isPreferredTool(pickaxe) || !canBlockBreak(player, block.location())) {
        continue;
      }
      for (ItemRef drop : block.drops(pickaxe, player)) {
        block.world().dropItemNaturally(block.center().position(), drop);
      }
      fx(block.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .particle(Particles.ITEM_SLIME, 6, 0.3D, 0.3D, 0.3D, 0D, 0D);
      block.setType(Id.minecraft("air"), true);
      eaten++;
      for (BlockFace side : SIDES) {
        BlockRef next = block.relative(side);
        if (seen.add(next)) {
          queue.add(next);
        }
      }
    }
    return eaten > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean rock(Id type) {
    String path = type.path();
    return path.equals("stone") || path.contains("deepslate") || path.endsWith("_ore") || path.equals("cobblestone")
        || path.equals("andesite") || path.equals("diorite") || path.equals("granite") || path.equals("tuff");
  }

  private static ItemRef pickaxe(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isPickaxe(item)) {
        return item;
      }
    }
    return null;
  }

  @ConfigDescription("Your harmful splash brews eat through stone and ore at your hotbar pickaxe's tier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one splash eats at levels 1, 2 and 3.", impact = "Higher values dig bigger holes.")
    int[] blocksByLevel = {2, 4, 8};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
