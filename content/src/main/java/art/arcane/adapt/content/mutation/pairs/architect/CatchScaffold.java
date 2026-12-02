package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Golemancy, third ability: when one of your golems falls four blocks or more, or drops toward lava
 * or the void, a scaffold of tinted glass appears under it and holds it for a while.
 */
public final class CatchScaffold extends PairAbility<CatchScaffold.Config> {
  private final ArchitectTemporaryBlocks scaffolds;
  private final Map<UUID, Long> caughtAt = new ConcurrentHashMap<>();

  public CatchScaffold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
    setInterval(250);
    scaffolds = new ArchitectTemporaryBlocks(this, "architect-catch-scaffold", (BlockRef block) -> {
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().catchEveryMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    scaffolds.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    scaffolds.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    scaffolds.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    scaffolds.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    scaffolds.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    scaffolds.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ChunkEvent e) {
    scaffolds.on(e);
  }

  @Override
  public void onTick() {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef owner = data.player();
      if (owner == null || getActiveLevel(owner) <= 0) {
        continue;
      }
      for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
        MobRef golem = handle.entity();
        if (golem != null && golem.isValid() && !golem.isOnGround() && falling(golem)) {
          AdaptApi.scheduler().runEntity(golem, () -> fire(owner, golem, golem.location(), false));
        }
      }
    }
  }

  private boolean falling(MobRef golem) {
    if (golem.fallDistance() >= getConfig().fallBlocks) {
      return true;
    }
    if (golem.velocity().y() >= -0.2D) {
      return false;
    }
    BlockRef below = golem.world().blockAt(golem.location());
    for (int d = 1; d <= 4; d++) {
      BlockRef next = below.relative(BlockFace.DOWN, d);
      if (next.y() < golem.world().minHeight() || next.type().path().equals("lava")) {
        return true;
      }
      if (!next.isAir()) {
        return false;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Long last = caughtAt.get(golem.uuid());
    if (last != null && now - last < byLevel(getConfig().catchEveryMillisByLevel, use.level())) {
      return Outcome.MISSED;
    }
    BlockRef under = golem.world().blockAt(golem.location()).relative(BlockFace.DOWN);
    int ticks = (int) (byLevel(getConfig().holdMillisByLevel, use.level()) / 50L);
    if (!scaffolds.raise(use.player(), under, ticks)) {
      return Outcome.MISSED;
    }
    caughtAt.put(golem.uuid(), now);
    golem.setFallDistance(0F);
    golem.setVelocity(golem.velocity().withY(0D));
    cue(under.center(), FxCue.of(ArchitectDeclarations.Cues.FOUNDATION_FORM), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .burst(Particles.CLOUD, 8, 0.5D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.7F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A falling golem of yours is caught on a short-lived scaffold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between catches for one golem at levels 1, 2 and 3, in milliseconds.", impact = "Lower values catch the same golem more often.")
    long[] catchEveryMillisByLevel = {60_000L, 40_000L, 20_000L};
    @ConfigDoc(value = "How long the scaffold holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave the golem more time to walk off.")
    long[] holdMillisByLevel = {10_000L, 15_000L, 20_000L};
    @ConfigDoc(value = "Fall height in blocks that counts as a fall worth catching.", impact = "Lower values catch shorter falls.")
    double fallBlocks = 4D;
  }
}
