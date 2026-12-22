package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.TemporaryBlockJournal;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.world.ChunkEvent;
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
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DEEPSLATE = Id.minecraft("deepslate");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
  private static final Id AIR = Id.minecraft("air");
  private final TemporaryBlockJournal journal = new TemporaryBlockJournal(this, "tragoul-cave-in",
      (BlockRef block, int tag) -> {
        TemporaryBlocks.release(block);
        if (block.type().equals(STONE) || block.type().equals(DEEPSLATE)) {
          block.setType(AIR, false);
        }
      });

  public CaveIn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().sealTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().wardByLevel, level), 2);
  }

  private static final int CRUMBLE_STAGE_TICKS = 4;
  private static final int FALL_TICKS = 4;
  private static final int FALL_STAGGER_TICKS = 2;
  private static final double FALL_HEIGHT = 2.5D;

  @Override
  protected void saved(PlayerRef player, RitesSaves.Save save) {
    Loc at = save.at();
    if (at.world().highestBlockY(at.blockX(), at.blockZ()) > at.blockY() + 1) {
      super.saved(player, save);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    journal.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    journal.stop();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    journal.on(e);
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
    int layers = byLevel(getConfig().wardByLevel, use.level());
    EffectInstance held = player.effect(ABSORPTION);
    if (layers > 0 && (held == null || held.amplifier() < layers - 1)) {
      player.addEffect(EffectInstance.of(ABSORPTION, ticks + getConfig().wardTicks, layers - 1).withParticles(false));
    }
    fallIn(shell);
    AdaptApi.scheduler().runAt(at, () -> crumble(player, shell, rock), ticks);
    TragoulCues.play(this, at.add(0, 1, 0), TragOulDeclarations.CUE_BURIAL,
        FxArgs.builder().id("earth", rock).integer("blocks", shell.size()).flag("closing", true).flag("falls", true)
            .build(), FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.ASH, 16, 0.8D)
            .chord(Sounds.BLOCK_STONE_PLACE, 1F, 0.6F, Sounds.BLOCK_POINTED_DRIPSTONE_LAND, 0.8F, 0.8F));
    return Outcome.lasting(player, ticks);
  }

  /**
   * The stone is solid from the first tick so the save holds; where block fly-ins draw, each piece is seen dropping
   * into its cell from above, the low ring first and the cap last.
   */
  private static void fallIn(List<Sealed> shell) {
    FlyInPort flyIns = FlyInPort.current();
    if (!flyIns.available()) {
      return;
    }
    int lowest = Integer.MAX_VALUE;
    for (Sealed sealed : shell) {
      lowest = Math.min(lowest, sealed.block().y());
    }
    for (Sealed sealed : shell) {
      int layer = sealed.block().y() - lowest;
      Loc cell = sealed.block().center();
      FlyInSpec drop = new FlyInSpec(1, FALL_TICKS + (layer * FALL_STAGGER_TICKS), 0D, Sounds.BLOCK_STONE_PLACE);
      flyIns.flyBlock(sealed.block().state(), cell.add(0D, FALL_HEIGHT + layer, 0D), cell, drop);
    }
  }

  /** The shell breaks off in order, top first, where staged breaking exists; elsewhere it opens at once. */
  private void crumble(PlayerRef player, List<Sealed> shell, Id rock) {
    BreakWavePort waves = BreakWavePort.current();
    if (!waves.available()) {
      open(shell, rock);
      return;
    }
    List<Sealed> ordered = new ArrayList<>(shell);
    ordered.sort((Sealed a, Sealed b) -> Integer.compare(b.block().y(), a.block().y()));
    List<BlockRef> blocks = new ArrayList<>(ordered.size());
    for (Sealed sealed : ordered) {
      blocks.add(sealed.block());
    }
    if (!waves.start(player, blocks, new BreakWaveSpec(2, CRUMBLE_STAGE_TICKS, (BlockRef block) -> {
      for (Sealed sealed : ordered) {
        if (sealed.block().x() == block.x() && sealed.block().y() == block.y() && sealed.block().z() == block.z()) {
          open(List.of(sealed), rock);
        }
      }
    }, null))) {
      open(shell, rock);
    }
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
        close(player, world.blockAt(x + side[0], y + dy, z + side[1]), rock, occupied, shell);
      }
    }
    close(player, world.blockAt(x, y + 2, z), rock, occupied, shell);
    close(player, world.blockAt(x, y - 1, z), rock, occupied, shell);
    return shell;
  }

  private void close(PlayerRef player, BlockRef block, Id rock, Set<Long> occupied, List<Sealed> shell) {
    boolean open = block.isAir() || (block.isReplaceable() && !block.isLiquid());
    if (!open || occupied.contains(key(block.x(), block.y(), block.z())) || !canBlockPlace(player, block.location())
        || !journal.journal(block)) {
      return;
    }
    shell.add(new Sealed(block, block.state()));
    block.setType(rock, false);
    TemporaryBlocks.hold(block);
  }

  private void open(List<Sealed> shell, Id rock) {
    for (Sealed sealed : shell) {
      TemporaryBlocks.release(sealed.block());
      if (sealed.block().type().equals(rock)) {
        sealed.block().setState(sealed.before(), false);
      }
      journal.unjournal(sealed.block());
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

  @ConfigDescription("Last Rites seals you in stone underground. Up to six temporary hearts protect you for another fifteen seconds after the seal breaks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the stone stays closed at levels 1, 2 and 3.", impact = "Higher values keep you sealed away longer.")
    int[] sealTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Absorption levels granted by a successful seal at each rank.", impact = "Each level adds two temporary hearts.")
    int[] wardByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks of absorption beyond the seal duration.", impact = "Higher values give longer protection after the rock falls away.")
    int wardTicks = 300;
  }
}
