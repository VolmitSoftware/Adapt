package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Axes leading Architect, second ability: a thrown axe that hits one of your own recent placements breaks it and the
 * matching placements touching it, handing them back as Mason's Eraser does.
 */
public final class WreckingThrow extends PairAbility<WreckingThrow.Config> {
  private static final Id AIR = Id.minecraft("air");

  public WreckingThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/wrecking_throw"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraBlocksByLevel, level), 1);
  }

  /**
   * Records a placement whose item a plain break would hand back whole: no block entity, no stored data, and the
   * block is what the item places. Any placement at a spot clears what was recorded there.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    BlockRef block = e.block();
    Placements.forget(block);
    ItemRef hand = e.itemInHand();
    if (getActiveLevel(e.player()) > 0 && ArchitectBuilds.placedState(hand) != null
        && hand.type().equals(block.state().placementItem()) && block.blockEntityData() == null) {
      Placements.record(e.player(), block, hand.type());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    Placements.forget(e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPistonEvent e) {
    for (BlockRef moved : e.blocks()) {
      Placements.forget(moved);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    BlockRef block = impact.hitBlock();
    if (block == null || getActiveLevel(player) <= 0 || !Placements.placedBy(player, block)) {
      return;
    }
    fire(player, null, block.location(), false, block);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef origin = context(BlockRef.class);
    if (origin == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id type = origin.type();
    int left = 1 + byLevel(getConfig().extraBlocksByLevel, use.level());
    if (BreakWavePort.current().available()) {
      List<BlockRef> build = AxesKit.connected(origin, left, (BlockRef block) -> block.type().equals(type)
          && Placements.placedBy(player, block) && canBlockBreak(player, block.location()));
      if (AxeFidelity.wave(player, build, Math.max(4, build.size() * 2), (BlockRef block) -> {
        Id item = block.type().equals(type) ? Placements.placedItem(player, block) : null;
        if (item == null) {
          return;
        }
        AxeFidelity.flyIn(AdaptApi.platform().host().items().isItem(item)
            ? AdaptApi.platform().host().items().create(item, 1) : null, block.center(), player);
        giveBack(player, item);
        block.setType(AIR, true);
        Placements.forget(block);
      }, null)) {
        return Outcome.INSTANT;
      }
    }
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(origin);
    seen.add(origin);
    int broken = 0;
    while (!open.isEmpty() && broken < left) {
      BlockRef block = open.poll();
      Id item = block.type().equals(type) ? Placements.placedItem(player, block) : null;
      if (item == null || !canBlockBreak(player, block.location())) {
        continue;
      }
      giveBack(player, item);
      block.setType(AIR, true);
      Placements.forget(block);
      broken++;
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            BlockRef next = block.relative(x, y, z);
            if (seen.add(next)) {
              open.add(next);
            }
          }
        }
      }
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    cue(origin.center(), new FxCue(AxesDeclarations.CUE_WRECK_RING, FxArgs.builder().id("block", type).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          GearRigs.shock(this, origin.center().add(0D, -0.5D, 0D), 0.3D, 1.6D, type, 10, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          fallback.sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 1.1F);
        });
    return Outcome.INSTANT;
  }

  private static void giveBack(PlayerRef player, Id type) {
    ItemOps items = AdaptApi.platform().host().items();
    if (!items.isItem(type)) {
      return;
    }
    for (ItemRef left : player.inventory().addItem(items.create(type, 1))) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @ConfigDescription("A thrown axe into your own recent placements breaks them and the matching ones touching it, handed back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Matching placements broken past the one hit, at levels 1, 2 and 3.", impact = "Higher values clear more of a build at once.")
    int[] extraBlocksByLevel = {2, 4, 6};
  }
}
