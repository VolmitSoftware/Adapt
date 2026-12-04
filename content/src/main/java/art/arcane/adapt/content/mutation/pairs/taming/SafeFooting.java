package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Architect, first ability: when your pet would fall far or step into lava, a tinted glass block forms
 * under it for a few seconds, as Magic Foundation places its blocks. Where blocks are registered it is Magic
 * Foundation's own block, forming, holding, flickering and fading before it removes itself.
 */
public final class SafeFooting extends PairAbility<SafeFooting.Config> {
  private final Map<UUID, Long> caughtAt = new ConcurrentHashMap<>();
  private final ArchitectTemporaryBlocks footing = new ArchitectTemporaryBlocks(this, "taming-safe-footing",
      (BlockRef block) -> {
      });

  public SafeFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    requires(ArchitectFoundation.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().petGapMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    footing.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    caughtAt.clear();
    footing.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    footing.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    footing.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    footing.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    footing.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    footing.on(e);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  private void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || PetEvents.level(ArchitectFoundation.ID, player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    long gap = byLevel(getConfig().petGapMillisByLevel, level);
    double fall = byLevel(getConfig().fallByLevel, level);
    for (LivingRef pet : TamePets.near(player, getConfig().radius)) {
      Long last = caughtAt.get(pet.uuid());
      if ((last == null || now - last >= gap) && (pet.isInLava() || falling(pet, fall))) {
        fire(player, null, pet.location(), false, pet);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    if (pet == null) {
      return Outcome.MISSED;
    }
    boolean lava = pet.isInLava();
    BlockRef floor = lava ? pet.world().blockAt(pet.location()) : landing(pet);
    if (floor == null || (!floor.isAir() && !floor.isLiquid()) || !canBlockPlace(use.player(), floor.location())) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, getConfig().holdTicks));
    if (!foundation(floor, ticks)) {
      // The temporary glass only fills air, so a lava catch stands on the air just above the lava.
      floor = lava ? floor.relative(BlockFace.UP) : floor;
      if (!floor.isAir() || !footing.raise(use.player(), floor, ticks)) {
        return Outcome.MISSED;
      }
    }
    Loc spot = floor.location();
    long now = System.currentTimeMillis();
    caughtAt.put(pet.uuid(), now);
    if (caughtAt.size() > 512) {
      caughtAt.values().removeIf((Long at) -> now - at > 600_000L);
    }
    pet.setFallDistance(0F);
    if (lava) {
      pet.setFireTicks(0);
      pet.teleport(spot.add(0.5D, 1D, 0.5D), TeleportCause.PLUGIN);
    }
    GuardFx.cue(this, spot.add(0.5D, 1D, 0.5D), ArchitectDeclarations.Cues.FOUNDATION_FORM, FxArgs.builder().build(),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, use.player(), (FxEmitter fx) -> fx.burst(Particles.END_ROD, 6, 0.4D));
    return Outcome.INSTANT;
  }

  /** Raises Magic Foundation's registered block at {@code floor} and steps it through its phases; false where unregistered. */
  private static boolean foundation(BlockRef floor, int ticks) {
    if (!ArchitectDeclarations.FOUNDATION.place(floor, ticks)) {
      return false;
    }
    ArchitectDeclarations.FOUNDATION.setState(floor, ArchitectDeclarations.PHASE, ArchitectDeclarations.FORMING);
    Loc spot = floor.location();
    AdaptApi.scheduler().runAt(spot, () -> phase(floor, ArchitectDeclarations.SOLID), Math.min(4, ticks));
    AdaptApi.scheduler().runAt(spot, () -> phase(floor, ArchitectDeclarations.FLICKERING), Math.max(1, ticks - 20));
    AdaptApi.scheduler().runAt(spot, () -> phase(floor, ArchitectDeclarations.FADING), Math.max(1, ticks - 5));
    return true;
  }

  private static void phase(BlockRef floor, int value) {
    if (ArchitectDeclarations.FOUNDATION.is(floor)) {
      ArchitectDeclarations.FOUNDATION.setState(floor, ArchitectDeclarations.PHASE, value);
    }
  }

  private static boolean falling(LivingRef pet, double fall) {
    return !pet.isOnGround() && pet.fallDistance() >= fall && pet.velocity().y() < 0D;
  }

  /** The air block the falling pet will reach next, one tick of its fall below its feet. */
  private static @Nullable BlockRef landing(LivingRef pet) {
    Loc at = pet.location();
    double drop = Math.max(1D, -pet.velocity().y());
    BlockRef below = pet.world().blockAt(at.add(0, -drop, 0));
    return below.isAir() ? below : null;
  }

  @ConfigDescription("A tinted glass block catches your pet when it would fall far or walk into lava.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fall height in blocks from which a pet is caught, at levels 1, 2 and 3.", impact = "Lower values catch shorter falls.")
    double[] fallByLevel = {6D, 5D, 4D};
    @ConfigDoc(value = "Time before the same pet is caught again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values catch the same pet more often.")
    long[] petGapMillisByLevel = {30_000L, 20_000L, 10_000L};
    @ConfigDoc(value = "Ticks the glass stays before it turns back.", impact = "Higher values leave the footing longer.")
    long holdTicks = 200L;
    @ConfigDoc(value = "Radius around you in which pets are watched, in blocks.", impact = "Higher values watch farther pets.")
    double radius = 32D;
  }
}
