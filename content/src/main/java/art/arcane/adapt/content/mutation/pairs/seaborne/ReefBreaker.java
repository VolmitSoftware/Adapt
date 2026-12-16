package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTurtlesMiningSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Seaborne leading Architect, second ability: monument blocks mine faster underwater and drop as themselves. */
public final class ReefBreaker extends PairAbility<ReefBreaker.Config> {
  private static final String SLOT = "reef-breaker";
  private static final Set<Id> MONUMENT = Set.of(Id.minecraft("prismarine"), Id.minecraft("prismarine_bricks"),
      Id.minecraft("dark_prismarine"), Id.minecraft("sea_lantern"), Id.minecraft("prismarine_slab"),
      Id.minecraft("prismarine_brick_slab"), Id.minecraft("dark_prismarine_slab"), Id.minecraft("prismarine_stairs"),
      Id.minecraft("prismarine_brick_stairs"), Id.minecraft("dark_prismarine_stairs"), Id.minecraft("prismarine_wall"),
      Id.minecraft("wet_sponge"), Id.minecraft("sponge"));

  public ReefBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sea_lantern"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().speedByLevel, level), 1), 1);
    statLore(v, onOff(level >= getConfig().wholeDropLevel), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isInWater() || !MONUMENT.contains(e.block().type())
        || SeaborneKit.level(player, SeaborneTurtlesMiningSpeed.ID) <= 0 || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED,
        byLevel(getConfig().speedByLevel, level) - 1D, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().boostTicks);
  }

  /** Swaps the drops once the block is gone, so a break another plugin cancels later pays nothing. */
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level < getConfig().wholeDropLevel || !player.isInWater() || !player.gameMode().isSurvivalLike()
        || e.items().isEmpty() || !MONUMENT.contains(e.brokenState().type())) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    // Only a sea lantern needs reassembly. Slabs and other whole-block drops retain their actual count.
    Id type = e.brokenState().type();
    if (Id.minecraft("sea_lantern").equals(type)) {
      if (e.items().size() != 1) {
        return Outcome.MISSED;
      }
      ItemEntityRef drop = e.items().getFirst();
      if (drop.isDead() || !Id.minecraft("prismarine_crystals").equals(drop.item().type())) {
        return Outcome.MISSED;
      }
      drop.setItem(SeaborneKit.item(type, 1));
    }
    cue(e.block().center(), FxCue.of(SeaborneDeclarations.Cues.REEF_SHARDS), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Turtle Miner mines prismarine, sea lanterns and other monument blocks much faster, and from level 2 they drop as themselves.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times the mining speed on monument blocks at levels 1, 2 and 3.", impact = "Higher values mine monuments faster.")
    double[] speedByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Level from which monument blocks drop as themselves.", impact = "Lower values unlock whole drops sooner.")
    int wholeDropLevel = 2;
    @ConfigDoc(value = "Ticks each boost lasts after a swing.", impact = "Higher values keep the boost between swings.")
    int boostTicks = 40;
  }
}
