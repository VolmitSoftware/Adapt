package art.arcane.adapt.content.mutation.pairs.tragoul;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** TragOul leading Pickaxe, third ability: a Last Rites save underground seals you in stone for a moment. */
public final class CaveIn extends RitesSaveAbility<CaveIn.Config> {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DEEPSLATE = Id.minecraft("deepslate");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

  public CaveIn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().sealTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void saved(PlayerRef player, RitesSaves.Save save) {
    Loc at = save.at();
    if (at.world().highestBlockY(at.blockX(), at.blockZ()) > at.blockY() + 1) {
      super.saved(player, save);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    RitesSaves.Save save = context(RitesSaves.Save.class);
    if (save == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = save.at();
    Id rock = at.blockY() < 0 ? DEEPSLATE : STONE;
    List<Sealed> shell = seal(player, at, rock);
    if (shell.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().sealTicksByLevel, use.level());
    AdaptApi.scheduler().runAt(at, () -> open(shell, rock), ticks);
    fx(at.add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.ASH, 16, 0.8D)
        .chord(Sounds.BLOCK_STONE_PLACE, 1F, 0.6F, Sounds.BLOCK_POINTED_DRIPSTONE_LAND, 0.8F, 0.8F);
    return Outcome.lasting(player, ticks);
  }

  private List<Sealed> seal(PlayerRef player, Loc at, Id rock) {
    WorldRef world = at.world();
    int x = at.blockX();
    int y = at.blockY();
    int z = at.blockZ();
    Set<Long> occupied = occupied(player, at);
    List<Sealed> shell = new ArrayList<>();
    for (int dy = 0; dy <= 1; dy++) {
      for (int[] side : SIDES) {
        close(world.blockAt(x + side[0], y + dy, z + side[1]), rock, occupied, shell);
      }
    }
    close(world.blockAt(x, y + 2, z), rock, occupied, shell);
    close(world.blockAt(x, y - 1, z), rock, occupied, shell);
    return shell;
  }

  private static void close(BlockRef block, Id rock, Set<Long> occupied, List<Sealed> shell) {
    boolean open = block.isAir() || (block.isReplaceable() && !block.isLiquid());
    if (!open || occupied.contains(key(block.x(), block.y(), block.z()))) {
      return;
    }
    shell.add(new Sealed(block, block.state()));
    block.setType(rock, false);
  }

  private static void open(List<Sealed> shell, Id rock) {
    for (Sealed sealed : shell) {
      if (sealed.block().type().equals(rock)) {
        sealed.block().setState(sealed.before(), false);
      }
    }
  }

  /** Cells another entity stands in, so the stone never closes on a mob or a player. */
  private static Set<Long> occupied(PlayerRef player, Loc at) {
    Set<Long> cells = new HashSet<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), 3D, 3D, 3D)) {
      if (entity.uuid().equals(player.uuid())) {
        continue;
      }
      Loc spot = entity.location();
      int height = Math.max(1, (int) Math.ceil(entity.height()));
      for (int dy = 0; dy < height; dy++) {
        cells.add(key(spot.blockX(), spot.blockY() + dy, spot.blockZ()));
      }
    }
    return cells;
  }

  private static long key(int x, int y, int z) {
    return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
  }

  private record Sealed(BlockRef block, BlockStateRef before) {
  }

  @ConfigDescription("A Last Rites save underground closes stone around you for a moment, then the rock goes back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the stone stays closed at levels 1, 2 and 3.", impact = "Higher values keep you sealed away longer.")
    int[] sealTicksByLevel = {40, 60, 80};
  }
}
