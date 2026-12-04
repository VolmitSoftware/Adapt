package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;

/**
 * Herbalism leading Pickaxe, second ability: sneak-placing moss on stone or deepslate blooms it outward like Spore
 * Bloom's mushrooms, turning the stone around it to moss and cobble to mossy cobble.
 */
public final class MossBloom extends PairAbility<MossBloom.Config> {
  private static final Id MOSS = Id.minecraft("moss_block");
  private static final Set<Id> STONE = Set.of(Id.minecraft("stone"), Id.minecraft("deepslate"), Id.minecraft("tuff"),
      Id.minecraft("andesite"), Id.minecraft("diorite"), Id.minecraft("granite"));
  private static final Map<Id, Id> MOSSY = Map.of(
      Id.minecraft("cobblestone"), Id.minecraft("mossy_cobblestone"),
      Id.minecraft("stone_bricks"), Id.minecraft("mossy_stone_bricks"));

  public MossBloom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
    requires(HerbalismSporeBloom.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    BlockRef below = e.block().relative(0, -1, 0);
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !MOSS.equals(e.block().type())
        || getActiveLevel(player) <= 0 || !(STONE.contains(below.type()) || (e.against() != null && STONE.contains(e.against().type())))
        || HerbalismParts.level(HerbalismSporeBloom.ID, player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), false, e.block());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    PlayerRef player = use.player();
    if (center == null) {
      return Outcome.MISSED;
    }
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    int changed = 0;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dy = -radius; dy <= radius; dy++) {
        for (int dz = -radius; dz <= radius; dz++) {
          if ((dx * dx) + (dy * dy) + (dz * dz) > radius * radius || changed >= getConfig().maxBlocks) {
            continue;
          }
          BlockRef block = center.relative(dx, dy, dz);
          Id type = block.type();
          Id into = STONE.contains(type) ? MOSS : MOSSY.get(type);
          if (into == null || !exposed(block) || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
            continue;
          }
          block.setType(into, false);
          HerbalismSporeBloom.creep(this, player, block, into);
          changed++;
        }
      }
    }
    if (changed <= 0) {
      return Outcome.MISSED;
    }
    cue(center.center(), new FxCue(Id.adapt("herbalism/moss_bloom"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          NatureLooks.creepRig(this, center.center().add(0, 0.5D, 0), 0.3D, radius, 20, NatureLooks.MOSS, FxKind.AESTHETIC,
              player);
          emitter.particle(Particles.SPORE_BLOSSOM_AIR, 4, 0, 0.6D, 0, radius * 0.4D, 0.01D)
              .sound(Sounds.BLOCK_AZALEA_LEAVES_PLACE, 0.7F, 0.8F);
        });
    return Outcome.INSTANT;
  }

  private static boolean exposed(BlockRef block) {
    return block.relative(0, 1, 0).isAir() || block.relative(0, -1, 0).isAir() || block.relative(1, 0, 0).isAir()
        || block.relative(-1, 0, 0).isAir() || block.relative(0, 0, 1).isAir() || block.relative(0, 0, -1).isAir();
  }

  @ConfigDescription("Sneak-placing moss on stone blooms moss over the stone around it and turns cobble mossy.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the bloom at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more stone per moss block.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most blocks one bloom turns.", impact = "Lower values keep each bloom's work small.")
    int maxBlocks = 96;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
