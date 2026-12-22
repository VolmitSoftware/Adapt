package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Ranged, first ability: with a placeable block in the off hand, a fully drawn bow fires the block
 * instead of an arrow, and the block is placed where it lands if you could build there.
 */
public final class MasonryBolt extends PairAbility<MasonryBolt.Config> {
  private static final DataKey<Byte> BOLT = DataKey.adapt("masonry-bolt", DataCodecs.BYTE);
  private static final Id SNOWBALL = Id.minecraft("snowball");

  private final Map<UUID, Loc> starts = new ConcurrentHashMap<>();
  private final Map<UUID, Long> releases = playerState();

  public MasonryBolt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || e.force() < getConfig().fullDraw
        || !ShotFilter.launcher(getConfig().launchers, e.bow())) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Long released = releases.get(player.uuid());
    if (released != null && released == tick) {
      e.setCancelled(true);
      return;
    }
    if (getActiveLevel(player) <= 0 || ArchitectBuilds.placedState(player.inventory().offHand()) == null) {
      return;
    }
    if (fire(player, null, player.eyeLocation(), false, e)) {
      e.setCancelled(true);
      releases.put(player.uuid(), tick);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef bolt = e.projectile();
    if (bolt == null || bolt.data() == null || !bolt.data().has(BOLT) || !(bolt.shooter() instanceof PlayerRef player)) {
      return;
    }
    e.setCancelled(true);
    bolt.remove();
    ItemRef block = bolt.item();
    BlockRef hit = e.hitBlock();
    BlockRef spot = hit != null && e.hitFace() != null ? hit.relative(e.hitFace())
        : bolt.world().blockAt(bolt.location());
    land(player, block, spot, starts.remove(bolt.uuid()));
  }

  private void land(PlayerRef player, ItemRef block, BlockRef spot, Loc start) {
    double range = getActiveLevel(player) <= 0 ? 0D : byLevel(getConfig().rangeByLevel, getActiveLevel(player));
    BlockStateRef state = ArchitectBuilds.placedState(block);
    if (state != null && start != null && spot.location().distanceSquared(start) <= range * range
        && (spot.isAir() || spot.isReplaceable()) && canBlockPlace(player, spot.location())
        && ProtectionProbes.attemptBlockPlaceProbe(player, spot)) {
      spot.setState(state, true);
      XpProvenance.recordPlacement(spot, null);
      fx(spot.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 0.9F);
    } else if (block != null && !block.isEmpty()) {
      spot.world().dropItemNaturally(spot.center().position(), block);
    }
  }

  /** Fires the block itself on the arrow's arc; it places where it first strikes, or drops when it may not. */
  private boolean fireModded(PlayerRef player, ItemRef carried, Loc eye, Vec3 velocity) {
    BlockStateRef state = ArchitectBuilds.placedState(carried);
    if (state == null) {
      return false;
    }
    return ThrownPort.current().throwBlock(player, state, eye, velocity, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(6D)
        .gravity(0.05D)
        .drag(0.01D)
        .lifetimeTicks(200)
        .keeps(carried)
        .onHit((ThrownHit hit) -> {
          hit.thrown().remove();
          Vec3 back = hit.velocity().lengthSquared() < 1.0E-6D ? new Vec3(0D, 0.3D, 0D)
              : hit.velocity().normalize().multiply(-0.3D);
          BlockRef spot = hit.at().world().blockAt(hit.at().add(back));
          land(player, carried, spot, eye);
        })
        .build()).isPresent();
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (e == null || ArchitectBuilds.placedState(off) == null) {
      return Outcome.MISSED;
    }
    ItemRef carried = off.copyWithAmount(1);
    Vec3 velocity = e.projectile().velocity();
    Loc eye = player.eyeLocation();
    if (ThrownPort.current().available() && fireModded(player, carried, eye, velocity)) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off);
      fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.8F, 0.6F);
      return Outcome.INSTANT;
    }
    ProjectileRef launched = player.launchProjectile(SNOWBALL, (ProjectileRef ball) -> {
      ball.setItem(carried);
      ball.setVelocity(velocity);
      ball.data().set(BOLT, (byte) 1);
    });
    if (launched == null) {
      return Outcome.MISSED;
    }
    if (starts.size() > 512) {
      starts.clear();
    }
    starts.put(launched.uuid(), eye);
    off.setAmount(off.amount() - 1);
    player.inventory().setOffHand(off);
    fx(eye, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_SNOWBALL_THROW, 0.8F, 0.6F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A fully drawn bow fires the block in your off hand, placed where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a fired block can be placed at levels 1, 2 and 3, in blocks.", impact = "Higher values build farther away.")
    int[] rangeByLevel = {32, 48, 64};
    @ConfigDoc(value = "Least bow draw, 0 to 1, that fires a block.", impact = "Lower values fire blocks from shorter draws.")
    double fullDraw = 0.95D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_000L, 1_000L};
    }
  }
}
