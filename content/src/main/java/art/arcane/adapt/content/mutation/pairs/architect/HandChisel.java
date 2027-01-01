package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Architect leading Unarmed, third ability: punching a stone block you placed turns it into its next stonecutter shape
 * in place, stone to bricks to chiseled and so on, up to a number of steps from what you placed.
 */
public final class HandChisel extends PairAbility<HandChisel.Config> {
  private static final List<List<String>> CHAINS = List.of(
      List.of("stone", "stone_bricks", "chiseled_stone_bricks"),
      List.of("cobbled_deepslate", "polished_deepslate", "deepslate_bricks", "deepslate_tiles", "chiseled_deepslate"),
      List.of("sandstone", "cut_sandstone", "chiseled_sandstone"),
      List.of("red_sandstone", "cut_red_sandstone", "chiseled_red_sandstone"),
      List.of("blackstone", "polished_blackstone", "polished_blackstone_bricks", "chiseled_polished_blackstone"),
      List.of("tuff", "polished_tuff", "tuff_bricks", "chiseled_tuff"),
      List.of("quartz_block", "quartz_bricks", "chiseled_quartz_block"),
      List.of("andesite", "polished_andesite"),
      List.of("granite", "polished_granite"),
      List.of("diorite", "polished_diorite"),
      List.of("end_stone", "end_stone_bricks"),
      List.of("copper_block", "cut_copper", "chiseled_copper"));
  private final PlacedBlocks placed = new PlacedBlocks(512);

  public HandChisel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stepsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (chain(e.block().type()) != null && getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    ItemRef hand = player.inventory().mainHand();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || (hand != null && !hand.isEmpty()) || (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_ERASER) ? BindingRoute.down(player, ArchitectDeclarations.BIND_ERASER) : player.isSneaking()) || getActiveLevel(player) <= 0) {
      return;
    }
    PlacedBlocks.Placement placement = placed.recorded(block);
    if (placement != null && placement.owner().equals(player.uuid()) && canBlockPlace(player, block.location())
        && fire(player, null, block.center(), false, new Chisel(block, placement.type()))) {
      e.setCancelled(true);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  /** The punched block and the type it was placed as. */
  record Chisel(BlockRef block, Id placedAs) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Chisel chisel = context(Chisel.class);
    List<String> chain = chisel == null ? null : chain(chisel.placedAs());
    if (chain == null) {
      return Outcome.MISSED;
    }
    BlockRef block = chisel.block();
    int start = chain.indexOf(chisel.placedAs().path());
    int now = chain.indexOf(block.type().path());
    int last = Math.min(chain.size() - 1, start + byLevel(getConfig().stepsByLevel, use.level()));
    if (now < 0 || now >= last) {
      return Outcome.MISSED;
    }
    Id next = Id.minecraft(chain.get(now + 1));
    if (!AdaptApi.platform().host().items().isBlock(next)) {
      return Outcome.MISSED;
    }
    block.setType(next, true);
    cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.SHAPE_TWEEN), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .burst(Particles.blockCrack(block.state()), 6, 0.4D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.8F, 1.4F));
    return Outcome.INSTANT;
  }

  static @Nullable List<String> chain(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    for (List<String> chain : CHAINS) {
      if (chain.contains(type.path())) {
        return chain;
      }
    }
    return null;
  }

  @ConfigDescription("Punching your placed stone turns it into its next stonecutter shape.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shapes deep a punched block can go from what you placed at levels 1, 2 and 3.", impact = "Higher values carve finer shapes.")
    int[] stepsByLevel = {1, 2, 3};
  }
}
