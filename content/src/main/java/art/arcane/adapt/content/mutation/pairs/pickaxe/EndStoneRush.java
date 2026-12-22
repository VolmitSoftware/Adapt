package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Rift, third ability: Obsidian Rush also speeds up end stone and purpur. */
public final class EndStoneRush extends PairAbility<EndStoneRush.Config> {
  public static final Set<Id> END_BLOCKS = Set.of(Id.minecraft("end_stone"), Id.minecraft("end_stone_bricks"),
      Id.minecraft("end_stone_brick_slab"), Id.minecraft("end_stone_brick_stairs"), Id.minecraft("end_stone_brick_wall"),
      Id.minecraft("purpur_block"), Id.minecraft("purpur_pillar"), Id.minecraft("purpur_slab"),
      Id.minecraft("purpur_stairs"));
  private static final String SLOT = "end-stone-rush";

  private static final Rgb PINPRICK = Rgb.of(0xBB8ADD);

  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());
  private final Map<UUID, BlockPos> lastBlock = new ConcurrentHashMap<>();

  public EndStoneRush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_stone"));
    requires(PickaxeSignals.OBSIDIAN_RUSH);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!END_BLOCKS.contains(e.block().type())) {
      speed.end(player);
      lastBlock.remove(player.uuid());
      return;
    }
    if (!ItemKinds.isPickaxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || PickaxeSignals.active(PickaxeSignals.OBSIDIAN_RUSH, player) == null
        || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastBlock.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    boolean rushing = speed.active(player);
    speed.apply(player, byLevel(getConfig().speedByLevel, use.level()), Math.max(1, getConfig().durationTicks));
    if (use.at() != null) {
      BlockRef block = player.world().blockAt(use.at());
      if (!block.pos().equals(lastBlock.put(player.uuid(), block.pos()))) {
        Vec3 direction = player.location().direction();
        Vec3 face = direction.multiply(-0.5D);
        BlockStateRef state = block.state();
        cue(block.center(), new FxCue(PickaxesDeclarations.CUE_END_STONE_RUSH, FxArgs.builder()
                .id("block", block.type()).vector("direction", direction).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
                .particle(Particles.blockCrack(state), 4, face.x(), face.y(), face.z(), 0.1D, 0.08D)
                .particle(Particles.dust(PINPRICK, 0.4F), 2, face.x(), face.y(), face.z(), 0.08D, 0D)
                .sound(Sounds.BLOCK_STONE_HIT, 0.4F, 1.5F));
      }
    }
    return rushing ? Outcome.QUIET : Outcome.INSTANT;
  }

  @ConfigDescription("Obsidian Rush also speeds up mining end stone and purpur.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra break speed on end blocks at levels 1, 2 and 3.", impact = "Higher values mine the End faster.")
    double[] speedByLevel = {0.35D, 0.55D, 0.8D};
    @ConfigDoc(value = "Ticks the speed lasts after you start on a block.", impact = "Higher values cover slower breaks.")
    int durationTicks = 60;
  }
}
