package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Unarmed, first ability: blocks you placed recently break in one sneaking punch without a tool
 * and go back to your inventory, and clearing them builds Combo Chain stacks for the next fight.
 */
public final class KnuckleEraser extends PairAbility<KnuckleEraser.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(512);
  private final Map<UUID, Integer> cleared = playerState();

  public KnuckleEraser(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerStackByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (placed.isEmpty() || !(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_ERASER) ? BindingRoute.down(player, ArchitectDeclarations.BIND_ERASER) : player.isSneaking()) || Mutations.isTool(hand) || getActiveLevel(player) <= 0
        || !placed.placedBy(e.block(), player.uuid(), getConfig().windowMillis)
        || !canBlockBreak(player, e.block().location())) {
      return;
    }
    fire(player, null, e.block().center(), false, e.block());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    if (block == null || block.isAir()) {
      return Outcome.MISSED;
    }
    Id type = block.type();
    placed.forget(block);
    block.setType(Id.minecraft("air"), true);
    Erasing.giveBack(player, type, block);
    int count = cleared.getOrDefault(player.uuid(), 0) + 1;
    if (count >= byLevel(getConfig().blocksPerStackByLevel, use.level())
        && Combos.build(player, byLevel(getConfig().maxStacksByLevel, use.level()))) {
      count = 0;
    }
    cleared.put(player.uuid(), count);
    cue(player.eyeLocation().add(player.location().direction().multiply(0.6D)), FxCue.of(ArchitectDeclarations.Cues.KNUCKLE_POP),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fx(block.center(), FxPriority.COMBAT,
            FxKind.AESTHETIC, player)
            .burst(Particles.CRIT, 4, 0.3D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your recent blocks break in one punch and clearing them builds Combo Chain stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks cleared per Combo Chain stack at levels 1, 2 and 3.", impact = "Lower values build stacks faster.")
    int[] blocksPerStackByLevel = {4, 3, 2};
    @ConfigDoc(value = "Most stacks clearing can build at levels 1, 2 and 3.", impact = "Higher values start fights with longer chains.")
    int[] maxStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "How long a placement can be punched out, in milliseconds.", impact = "Higher values let older placements come down.")
    long windowMillis = 120_000L;
  }
}
