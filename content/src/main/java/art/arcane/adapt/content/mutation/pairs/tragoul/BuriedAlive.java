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
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.TemporaryBlockJournal;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulShift;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * TragOul leading Excavation, second ability: a Last Rites save on soft ground sinks you two blocks into it and closes
 * the earth over you; when the time is up you climb back out and the ground is put back as it was.
 */
public final class BuriedAlive extends RitesSaveAbility<BuriedAlive.Config> {
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private static final Id AIR = Id.minecraft("air");
  private final TemporaryBlockJournal journal = new TemporaryBlockJournal(this, "tragoul-buried-alive", this::recover);

  public BuriedAlive(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().buriedTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().healthByLevel, level), 0), 2);
  }

  @Override
  protected void saved(PlayerRef player, RitesSaves.Save save) {
    Loc at = save.at();
    WorldRef world = at.world();
    if (soft(world.blockAt(at.blockX(), at.blockY() - 1, at.blockZ()))
        && soft(world.blockAt(at.blockX(), at.blockY() - 2, at.blockZ()))) {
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
    WorldRef world = at.world();
    int x = at.blockX();
    int y = at.blockY();
    int z = at.blockZ();
    Loc pocket = new Loc(world, x + 0.5D, y - 2D, z + 0.5D, at.yaw(), at.pitch());
    if (y - 2 < world.minHeight() || !AdaptApi.scheduler().ownsArea(at, 1D, 1D)
        || !SafeTeleport.allowsFixed(this, player, pocket) || !canBlockPlace(player, at)) {
      return Outcome.MISSED;
    }
    BlockRef upper = world.blockAt(x, y - 1, z);
    BlockRef lower = world.blockAt(x, y - 2, z);
    if (!soft(upper) || !soft(lower) || !canBlockBreak(player, upper.location())
        || !canBlockBreak(player, lower.location())) {
      return Outcome.MISSED;
    }
    if (!journal.journal(upper, earthTag(upper.type())) || !journal.journal(lower, earthTag(lower.type()))) {
      journal.unjournal(upper);
      return Outcome.MISSED;
    }
    Id earth = upper.type();
    List<Moved> moved = new ArrayList<>();
    dig(upper, moved);
    dig(lower, moved);
    fill(player, world.blockAt(x, y, z), earth, moved);
    for (int dy = 1; dy <= 2; dy++) {
      for (int[] side : SIDES) {
        fill(player, world.blockAt(x + side[0], y - dy, z + side[1]), earth, moved);
      }
    }
    if (!SafeTeleport.ready(this, player, pocket)) {
      restore(moved);
      return Outcome.MISSED;
    }
    if (!TragoulShift.move(player, pocket)) {
      player.teleport(pocket, TeleportCause.PLUGIN);
    }
    player.setFallDistance(0F);
    int ticks = byLevel(getConfig().buriedTicksByLevel, use.level());
    TragoulCues.play(this, at, TragOulDeclarations.CUE_BURIAL,
        FxArgs.builder().id("earth", earth).integer("blocks", moved.size()).flag("closing", true).build(),
        FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.ASH, 14, 0.6D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 1F, 0.6F));
    double heal = byLevel(getConfig().healthByLevel, use.level());
    AdaptApi.scheduler().runEntity(player, () -> rise(player, at, pocket, moved, heal), ticks,
        () -> AdaptApi.scheduler().runAt(at, () -> restore(moved)));
    return Outcome.lasting(player, ticks);
  }

  private void rise(PlayerRef player, Loc surface, Loc pocket, List<Moved> moved, double heal) {
    boolean inPocket = player.isOnline() && !player.isDead() && player.location().sameWorld(pocket)
        && player.location().distanceSquared(pocket) < 4D;
    if (inPocket && heal > 0D && player.health() < player.maxHealth()) {
      player.setHealth(Math.min(player.maxHealth(), player.health() + player.maxHealth() * heal));
    }
    if (inPocket && MotionLedger.port().available()) {
      AdaptApi.scheduler().runAt(surface, () -> {
        restore(moved);
        AdaptApi.scheduler().runEntity(player, () -> lift(player, surface));
      });
      return;
    }
    if (inPocket) {
      player.teleport(surface, TeleportCause.PLUGIN);
      player.setFallDistance(0F);
      TragoulCues.play(this, surface, TragOulDeclarations.CUE_BURIAL, FxArgs.builder().flag("closing", false).build(),
          FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
              .burst(Particles.ASH, 10, 0.5D)
              .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.8F));
    }
    AdaptApi.scheduler().runAt(surface, () -> restore(moved));
  }

  private void lift(PlayerRef player, Loc surface) {
    if (!player.isOnline()) {
      return;
    }
    if (!TragoulShift.move(player, surface)) {
      player.teleport(surface, TeleportCause.PLUGIN);
    }
    player.setFallDistance(0F);
    TragoulCues.play(this, surface, TragOulDeclarations.CUE_BURIAL, FxArgs.builder().flag("closing", false).build(),
        FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.ASH, 10, 0.5D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.8F));
  }

  private void restore(List<Moved> moved) {
    for (Moved block : moved) {
      TemporaryBlocks.release(block.block());
      if (block.block().type().equals(block.placed())) {
        block.block().setState(block.before(), false);
      }
      journal.unjournal(block.block());
    }
  }

  private static void dig(BlockRef block, List<Moved> moved) {
    moved.add(new Moved(block, block.state(), AIR));
    block.setType(AIR, false);
  }

  private void fill(PlayerRef player, BlockRef block, Id earth, List<Moved> moved) {
    if ((block.isAir() || (block.isReplaceable() && !block.isLiquid())) && canBlockPlace(player, block.location())
        && journal.journal(block)) {
      moved.add(new Moved(block, block.state(), earth));
      block.setType(earth, false);
      TemporaryBlocks.hold(block);
    }
  }

  /** The journal tag for ground dug out of {@code earth}: its soft ground index plus one; 0 is open air. */
  private static int earthTag(Id earth) {
    return ExcavationSoftFall.softGround().indexOf(earth.path()) + 1;
  }

  /** After a restart: earth that filled an open cell goes, and a dug cell gets its ground back. */
  private void recover(BlockRef block, int tag) {
    TemporaryBlocks.release(block);
    List<String> ground = ExcavationSoftFall.softGround();
    Id before = tag <= 0 || tag > ground.size() ? AIR : Id.minecraft(ground.get(tag - 1));
    if (block.isAir() || ExcavationSoftFall.isSoftGround(block.type())) {
      block.setType(before, false);
    }
  }

  private static boolean soft(BlockRef block) {
    return !block.hasData() && ExcavationSoftFall.isSoftGround(block.type());
  }

  private record Moved(BlockRef block, BlockStateRef before, Id placed) {
  }

  @ConfigDescription("Last Rites pulls you under soft ground. Stay in the refuge to recover up to half your maximum health as you emerge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks you stay buried at levels 1, 2 and 3.", impact = "Higher values keep you out of reach longer.")
    int[] buriedTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of maximum health restored on emerging at each rank.", impact = "Higher values restore more health.")
    double[] healthByLevel = {0.2D, 0.35D, 0.5D};
  }
}
