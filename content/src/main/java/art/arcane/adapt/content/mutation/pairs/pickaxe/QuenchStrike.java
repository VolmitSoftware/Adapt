package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Pickaxes leading Seaborne, third ability: mining a block next to lava while you are wet quenches the lava it
 * touches, sources to obsidian and flows to cobblestone, before it can reach you.
 */
public final class QuenchStrike extends PairAbility<QuenchStrike.Config> {
  static final Id LAVA = Id.minecraft("lava");
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST};

  public QuenchStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().quenchesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand()) || !wet(player)
        || !touchesLava(e.block())) {
      return;
    }
    fire(player, null, e.block().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef broken = player.world().blockAt(at);
    int left = byLevel(getConfig().quenchesByLevel, use.level());
    int quenched = 0;
    for (BlockFace face : FACES) {
      if (quenched >= left) {
        break;
      }
      BlockRef next = broken.relative(face);
      if (!LAVA.equals(next.type()) || !canBlockPlace(player, next.location())) {
        continue;
      }
      next.setType("0".equals(next.state().property("level")) ? OBSIDIAN : COBBLESTONE, true);
      quenched++;
      cue(next.center(), FxCue.of(PickaxesDeclarations.CUE_QUENCH_STRIKE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
              .particle(Particles.CLOUD, 6, 0, 0.3D, 0, 0.3D, 0.02D)
              .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 1.2F));
    }
    return quenched > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** In water, or out in the rain. */
  static boolean wet(PlayerRef player) {
    Loc at = player.location();
    return player.isInWater() || player.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  static boolean touchesLava(BlockRef block) {
    for (BlockFace face : FACES) {
      if (LAVA.equals(block.relative(face).type())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Mining beside lava while wet quenches the lava the mined block touched.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lava blocks quenched per mined block at levels 1, 2 and 3.", impact = "Higher values seal more lava at once.")
    int[] quenchesByLevel = {1, 2, 4};
  }
}
