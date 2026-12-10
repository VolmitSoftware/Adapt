package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

/** Seaborne leading Excavation, third ability: a thrown trident that hits soft ground digs a short hole and brings it back. */
public final class TridentSpade extends PairAbility<TridentSpade.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"),
      Id.minecraft("clay"), Id.minecraft("mud"));

  public TridentSpade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    BlockRef block = e.hitBlock();
    if (player == null || block == null || !SOFT.contains(block.type()) || getActiveLevel(player) <= 0
        || getActiveBlockBreakLevel(player, block.location()) <= 0) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    BlockRef top = e == null ? null : e.hitBlock();
    if (top == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef tool = player.inventory().mainHand();
    int dug = 0;
    BlockRef block = top;
    for (; dug < byLevel(getConfig().depthByLevel, use.level()); dug++) {
      if (!SOFT.contains(block.type()) || getActiveBlockBreakLevel(player, block.location()) <= 0) {
        break;
      }
      List<ItemRef> drops = block.drops(tool, player);
      if (BreakWavePort.current().available()
          && BreakWavePort.current().start(player, List.of(block), new BreakWaveSpec(1, 2 + (dug * 2),
          (BlockRef cracked) -> dig(player, cracked, drops), null))) {
        block = block.relative(BlockFace.DOWN);
        continue;
      }
      fx(block.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .particle(Particles.CLOUD, 4, 0D, 0D, 0D, 0.3D, 0.02D);
      dig(player, block, drops);
      block = block.relative(BlockFace.DOWN);
    }
    if (dug == 0) {
      return Outcome.MISSED;
    }
    fx(top.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.9F, 1F);
    return Outcome.INSTANT;
  }

  /** Digs the block out and sends its drops back; the wave calls it only while the struck block is still there. */
  private void dig(PlayerRef player, BlockRef block, List<ItemRef> drops) {
    block.setType(AIR, true);
    if (!AdaptApi.scheduler().runEntity(player, () -> deliver(player, drops), getConfig().returnTicks)) {
      deliver(player, drops);
    }
  }

  private static void deliver(PlayerRef player, List<ItemRef> drops) {
    if (!player.isOnline()) {
      return;
    }
    for (ItemRef drop : drops) {
      for (ItemRef left : player.inventory().addItem(drop)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
  }

  @ConfigDescription("A thrown trident that hits sand, gravel, clay or mud digs a short hole and brings the drops back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks dug straight down from the hit at levels 1, 2 and 3.", impact = "Higher values dig deeper holes.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks after the hit before the drops reach your inventory.", impact = "Higher values make the return take longer.")
    int returnTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
