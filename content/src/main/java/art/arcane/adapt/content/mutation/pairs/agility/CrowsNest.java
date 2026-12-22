package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Architect, third ability: an Air Dash thrown while looking 45 degrees or more up, with a full block
 * in the off hand, sets a perch of that block under the player at the top of the rise and refills Skyrunner's mid-air
 * charges. The perch is temporary unless the player sneaks on it, which keeps it as real blocks paid from the off hand.
 */
public final class CrowsNest extends PairAbility<CrowsNest.Config> {
  private static final Id CUE = Id.adapt("agility/crows_nest");
  private static final Id OWNER = Id.adapt("agility/crows_nest");
  private final TemporaryTerrain perches = new TemporaryTerrain(this, "agility-crows-nest");
  private final Map<UUID, Long> rising = playerState();
  private final Map<UUID, Perch> perched = playerState();

  public CrowsNest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
    requires(AgilityAirDash.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    perches.start();
    AgilityDash.onDash(OWNER, this::dashed);
  }

  @Override
  public void unregister() {
    perches.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int size = byLevel(getConfig().sizeByLevel, level);
    statLore(v, size + " x " + size, 1);
    statLore(v, Format.duration(getConfig().lifetimeSeconds * 1000L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (isRuntimeRegistered() && player.location().pitch() <= -getConfig().upwardPitch && getActiveLevel(player) > 0
        && ArchitectPlacement.placeable(player.inventory().offHand())) {
      rising.put(player.uuid(), AgilityMoves.now());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Long dashedAt = rising.get(player.uuid());
    if (dashedAt == null || e.to().y() > e.from().y()) {
      return;
    }
    rising.remove(player.uuid());
    if (AgilityMoves.now() - dashedAt <= getConfig().apexTicks && !player.isOnGround() && e.from().sameWorld(e.to())) {
      fire(player, null, e.to(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    Perch perch = perched.get(player.uuid());
    if (!e.isSneaking() || perch == null || !perch.lease.live()) {
      return;
    }
    BlockRef under = player.world().blockAt(player.location().add(0D, -0.2D, 0D));
    if (perch.lease.cells().stream().noneMatch((BlockRef cell) -> cell.pos().equals(under.pos()))) {
      return;
    }
    perched.remove(player.uuid());
    keep(player, perch);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = use.at() == null ? player.location() : use.at();
    ItemRef off = player.inventory().offHand();
    BlockStateRef state = ArchitectBuilds.placedState(off);
    if (state == null || !ArchitectPlacement.placeable(off)) {
      return Outcome.MISSED;
    }
    int half = byLevel(getConfig().sizeByLevel, use.level()) / 2;
    WorldRef world = at.world();
    int y = (int) Math.floor(at.y()) - 1;
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        changes.add(new TemporaryTerrain.BlockChange(world.blockAt(at.blockX() + dx, y, at.blockZ() + dz), state));
      }
    }
    TemporaryTerrain.Lease lease = perches.place(player, changes, (int) (getConfig().lifetimeSeconds * 20L),
        TemporaryTerrain.Rules.standard());
    if (lease == null) {
      return Outcome.MISSED;
    }
    perched.put(player.uuid(), new Perch(lease, off.copyWithAmount(1)));
    player.setFallDistance(0F);
    Skyrunner sky = AgilityMoves.skyrunner();
    if (sky == null || !sky.refreshCharge(player)) {
      AgilityMoves.refundAirCharges(player, Integer.MAX_VALUE);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    BlockRef center = world.blockAt(at.blockX(), y, at.blockZ());
    FxCue cue = new FxCue(CUE, AgilityMoves.args(this).id("block", state.type()).integer("size", half * 2 + 1).build());
    cue(center.center(), cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(state), 6, 0D, 0.55D, 0D, 0.3D, 0D)
        .particle(Particles.CLOUD, 3, 0D, 0.7D, 0D, 0.2D, 0.02D)
        .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 1.2F));
    return Outcome.QUIET;
  }

  /** Swaps the perch's leased cells for real placements, one off-hand block each, then inventory. */
  private void keep(PlayerRef player, Perch perch) {
    ArchitectPlacement placement = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    if (placement == null) {
      return;
    }
    List<BlockRef> cells = List.copyOf(perch.lease.cells());
    perch.lease.release();
    int kept = 0;
    for (BlockRef cell : cells) {
      if (placement.place(player, cell, perch.unit)) {
        kept++;
      }
    }
    if (kept > 0) {
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_PLACE, 0.5F, 0.9F);
    }
  }

  private record Perch(TemporaryTerrain.Lease lease, ItemRef unit) {
  }

  @ConfigDescription("An upward Air Dash with a block in the off hand sets a perch under you at the top and refills your air moves.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the perch at levels 1, 2 and 3; odd numbers center it under you.", impact = "Higher values set wider perches.")
    int[] sizeByLevel = {1, 1, 3};
    @ConfigDoc(value = "Seconds a perch stands unless you sneak on it to keep it.", impact = "Higher values leave perches longer.")
    long lifetimeSeconds = 30L;
    @ConfigDoc(value = "Degrees above level the look must be when the dash starts.", impact = "Lower values let flatter dashes set perches.")
    double upwardPitch = 45D;
    @ConfigDoc(value = "Ticks after the dash within which the top of the rise sets the perch.", impact = "Higher values catch slower rises.")
    long apexTicks = 40L;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
