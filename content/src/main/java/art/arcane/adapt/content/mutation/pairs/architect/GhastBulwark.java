package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Quat;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Nether, third ability: with Ghast Ward, the blocks you place while a ghast is hunting you set blast
 * proof for a while, so you can wall it off. A ghast hunts you for a while after it locks onto you or fires at you.
 */
public final class GhastBulwark extends PairAbility<GhastBulwark.Config> {
  private static final int MAX_SEAMS = 32;
  private static final Id SET_SPAWN = Id.minecraft("block.respawn_anchor.set_spawn");
  private final ArchitectBlockMarks proof = new ArchitectBlockMarks();
  private static final Id GHAST = Id.minecraft("ghast");
  private final Map<UUID, Window> windows = playerState();
  private final Map<UUID, Long> huntedAt = playerState();
  private final BlockOverlays seams = new BlockOverlays(this, Id.adapt("architect/ghast_bulwark"),
      ArchitectDeclarations.Cues.WARD_OVERLAY, MAX_SEAMS);

  /** A window of blast-proof placements: when it ends and how many blocks it still sets. */
  record Window(long untilMillis, int left) {
  }

  public GhastBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
    requires(NetherGhastWard.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().proofMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    if (!e.isCancelled() && GHAST.equals(e.entity().type())) {
      hunted(e.target());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    if (!e.isCancelled() && NetherBlastWard.isGhastFireball(e.projectile())
        && e.projectile().shooter() instanceof MobRef ghast) {
      hunted(ghast.target());
    }
  }

  private void hunted(LivingRef target) {
    if (target instanceof PlayerRef player && getActiveLevel(player) > 0) {
      huntedAt.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    int level = e.isCancelled() ? 0 : getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Window window = windows.get(player.uuid());
    if (window == null || window.untilMillis() < now) {
      Long hunted = huntedAt.get(player.uuid());
      NetherGhastWard ward = owned(NetherGhastWard.ID, NetherGhastWard.class);
      if (hunted == null || now - hunted > getConfig().huntMillis || ward == null || Parents.level(ward, player) <= 0) {
        return;
      }
      window = new Window(now + getConfig().windowMillis, byLevel(getConfig().blocksByLevel, level));
      windows.put(player.uuid(), window);
    }
    if (window.left() > 0) {
      fire(player, null, e.block().center(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled() && (proof.contains(e.block()) || seams.has(e.block()))) {
      proof.remove(e.block());
      seams.remove(e.block());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    proof.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    proof.spare(e.blocks());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    Window window = windows.get(player.uuid());
    if (block == null || window == null || window.left() <= 0) {
      return Outcome.MISSED;
    }
    windows.put(player.uuid(), new Window(window.untilMillis(), window.left() - 1));
    long proofMillis = byLevel(getConfig().proofMillisByLevel, use.level());
    int ticks = (int) Math.max(1L, proofMillis / 50L);
    proof.add(block, System.currentTimeMillis() + proofMillis);
    int faces = ArchitectPlain.openFaces(block);
    cue(block.center(), new FxCue(ArchitectDeclarations.Cues.WARD_SET, FxArgs.builder().integer("faces", faces).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.LAVA, 2, 0D, 0.5D, 0D, 0.4D, 0D)
            .particle(Particles.SMALL_FLAME, 3, 0D, 0.5D, 0D, 0.45D, 0D)
            .sound(SET_SPAWN, 0.25F, 1.6F));
    seams.show(player, block, FxArgs.builder().integer("faces", faces).build(), ticks);
    AdaptApi.scheduler().runAt(block.location(), () -> seams.expire(block), ticks);
    if ((faces & 1) != 0) {
      ArchitectPlain.packCard(this, block.center().add(0D, 0.52D, 0D), player, PackLook.EMBER_RING, SkillMaterial.NETHER_EMBER,
          1D, Quat.IDENTITY, 20);
    }
    if (window.left() == byLevel(getConfig().blocksByLevel, use.level())) {
      AdaptApi.scheduler().runAt(block.location(),
          () -> sfx(block.center(), Sounds.BLOCK_FIRE_EXTINGUISH, 0.2F, 1.4F, FxKind.AESTHETIC, player), ticks);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("With Ghast Ward, blocks you place while a ghast is hunting you are blast proof for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks set blast proof per window at levels 1, 2 and 3.", impact = "Higher values wall off more.")
    int[] blocksByLevel = {8, 16, 24};
    @ConfigDoc(value = "How long the blocks stay blast proof at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the wall up longer.")
    long[] proofMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "How long one window of blast-proof placements lasts, in milliseconds.", impact = "Lower values let a new window open sooner.")
    long windowMillis = 10_000L;
    @ConfigDoc(value = "How long after a ghast locks onto or fires at you you count as hunted, in milliseconds.", impact = "Higher values keep placements protected longer after the ghast's last move.")
    long huntMillis = 10_000L;
  }
}
