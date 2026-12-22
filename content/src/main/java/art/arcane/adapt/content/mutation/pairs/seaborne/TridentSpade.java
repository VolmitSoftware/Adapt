package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Set;

/** Seaborne leading Excavation, third ability: throw to excavate a column or crouch at impact to gather a wider patch. */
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
    ItemRef trident = e.projectile().item();
    ItemRef tool = trident == null || trident.isEmpty() ? SeaborneKit.item(SeaborneKit.TRIDENT, 1) : trident.copy();
    int depth = Math.clamp(byLevel(getConfig().depthByLevel, use.level()), 1, 6);
    int dug = excavate(player, top, tool, depth);
    if (dug > 0 && player.isSneaking()) {
      int radius = use.level() >= 2 ? 1 : 0;
      for (int x = -radius; x <= radius; x++) {
        for (int z = -radius; z <= radius; z++) {
          int distance = Math.abs(x) + Math.abs(z);
          if (distance > 0 && distance < use.level()) {
            excavate(player, top.relative(x, 0, z), tool, depth);
          }
        }
      }
    }
    if (dug == 0) {
      return Outcome.MISSED;
    }
    fx(top.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.9F, 1F);
    return Outcome.INSTANT;
  }

  private boolean mayDig(PlayerRef player, BlockRef block) {
    return player.isOnline() && player.world().equals(block.world()) && SOFT.contains(block.type())
        && !Mutations.farmed(block) && getActiveBlockBreakLevel(player, block.location()) > 0;
  }

  private int excavate(PlayerRef player, BlockRef top, ItemRef tool, int depth) {
    Loc mouth = top.center().add(0D, 0.5D, 0D);
    int dug = 0;
    for (BlockRef block = top; dug < depth && mayDig(player, block); block = block.relative(BlockFace.DOWN)) {
      Id expected = block.type();
      int layer = ++dug;
      List<ItemRef> drops = block.drops(tool, player);
      if (!BreakWavePort.current().available()
          || !BreakWavePort.current().start(player, List.of(block), new BreakWaveSpec(1, layer * 2,
          (BlockRef cracked) -> dig(player, cracked, expected, drops, mouth, layer), null))) {
        dig(player, block, expected, drops, mouth, layer);
      }
    }
    return dug;
  }

  /** Protection and provenance may change while the crack animation plays. */
  void dig(PlayerRef player, BlockRef block, Id expected, List<ItemRef> drops, Loc mouth, int depth) {
    if (!expected.equals(block.type()) || !mayDig(player, block)) {
      return;
    }
    BlockStateRef state = block.state();
    block.setType(AIR, true);
    Fx.cue(this, mouth, new FxCue(SeaborneDeclarations.Cues.SPADE_SPRAY, FxArgs.builder().id("block", state.type())
            .integer("depth", depth).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(state), 8, 0D, 0D, 0D, 0.25D, 0.15D));
    FlyInSpec flight = new FlyInSpec(1, getConfig().returnTicks, 0.6D, null);
    for (ItemRef drop : drops) {
      SeaborneKit.fly(this, player, drop, mouth, flight);
    }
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

  @ConfigDescription("Throw a trident into sand, gravel, clay or mud to bring the drops back. Crouch at impact for a cross at rank II or a three-by-three pit at rank III.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks dug straight down from the hit at levels 1, 2 and 3.", impact = "Higher values dig deeper holes.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks after the hit before the drops reach your inventory.", impact = "Higher values make the return take longer.")
    int returnTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
