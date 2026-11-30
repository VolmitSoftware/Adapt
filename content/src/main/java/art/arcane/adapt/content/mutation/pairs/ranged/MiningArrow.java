package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedRicochetBolt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Pickaxe, first ability: an arrow that hits stone, deepslate or ore breaks it as the best pickaxe in
 * the hotbar would, enchantments and Autosmelt included, once per arrow; at the top level the bounces of a Ricochet
 * Bolt arrow break the blocks they hit too.
 */
public final class MiningArrow extends PairAbility<MiningArrow.Config> {
  private static final ProjectileMemo<Boolean> SPENT = ProjectileMemo.create();
  private static final List<String> TIERS = List.of("wooden", "golden", "stone", "copper", "iron", "diamond", "netherite");
  private static final int HOTBAR = 9;
  private final Map<UUID, Long> chains = playerState();

  public MiningArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().bounceLevel, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e);
    BlockRef block = e.hitBlock();
    ProjectileRef arrow = e.projectile();
    if (player == null || SPENT.has(arrow) || !ArrowShots.stony(block.type()) || getActiveLevel(player) <= 0) {
      return;
    }
    SPENT.set(arrow, true);
    Long chain = chains.get(player.uuid());
    if (chain != null && RangedRicochetBolt.impactOf(arrow).count() > 0 && AdaptApi.clock().tick() <= chain) {
      if (dig(player, block)) {
        burst(player, block);
      }
      return;
    }
    fire(player, null, block.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null || !dig(player, e.hitBlock())) {
      return Outcome.MISSED;
    }
    if (use.level() >= getConfig().bounceLevel) {
      chains.put(player.uuid(), AdaptApi.clock().tick() + getConfig().bounceChainTicks);
    }
    burst(player, e.hitBlock());
    return Outcome.INSTANT;
  }

  /** Breaks {@code block} as the player holding their best hotbar pickaxe, then puts the hotbar back. */
  private boolean dig(PlayerRef player, BlockRef block) {
    if (!canBlockBreak(player, block.location())) {
      return false;
    }
    PlayerInventoryRef inventory = player.inventory();
    int pickSlot = bestPickaxe(inventory);
    if (pickSlot < 0) {
      return false;
    }
    int held = inventory.heldSlot();
    ItemRef heldItem = inventory.item(held);
    if (pickSlot != held) {
      inventory.setItem(held, inventory.item(pickSlot));
      inventory.setItem(pickSlot, heldItem);
    }
    boolean broke;
    try {
      broke = BonusBreaks.breakBlock(player, block, 1);
    } finally {
      if (pickSlot != held) {
        ItemRef pick = inventory.item(held);
        inventory.setItem(held, inventory.item(pickSlot));
        inventory.setItem(pickSlot, pick);
      }
    }
    return broke;
  }

  private static int bestPickaxe(PlayerInventoryRef inventory) {
    int best = -1;
    int bestTier = -1;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || !item.type().path().endsWith("_pickaxe")) {
        continue;
      }
      int tier = TIERS.indexOf(item.type().path().substring(0, item.type().path().length() - "_pickaxe".length()));
      if (tier > bestTier) {
        bestTier = tier;
        best = slot;
      }
    }
    return best;
  }

  private void burst(PlayerRef player, BlockRef block) {
    fx(block.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).burst(Particles.CRIT, 6, 0.4D);
  }

  @ConfigDescription("An arrow that hits stone, deepslate or ore breaks it as your best hotbar pickaxe would.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which Ricochet Bolt bounces of the arrow break the blocks they hit too.", impact = "Lower values unlock the bounce digging sooner.")
    int bounceLevel = 3;
    @ConfigDoc(value = "Ticks after a dig in which the shot's ricochet bounces keep digging.", impact = "Higher values let longer bounce chains dig.")
    int bounceChainTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
