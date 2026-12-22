package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Rift leading Excavation, first ability: a pearl landing on soft ground blows out a hollow under you, and the loose
 * soil flies at nearby mobs as clods.
 */
public final class CraterLanding extends PairAbility<CraterLanding.Config> {
  private static final Id CUE = Id.adapt("rift/crater_landing");
  private static final Id CLOD = Id.adapt("rift/crater_clod");

  private static final double CLOD_GRAVITY = 0.04D;

  public CraterLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().widthByLevel, level);
    statLore(v, width + " x " + width, 1);
    statLore(v, byLevel(getConfig().clodsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isPearl(e)) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    WorldRef world = at.world();
    int width = byLevel(getConfig().widthByLevel, use.level());
    int minX = (int) Math.floor(at.x() - ((width - 1) / 2D));
    int minZ = (int) Math.floor(at.z() - ((width - 1) / 2D));
    int y = at.blockY() - 1;
    if (!ExcavationSoftFall.isSoftGround(world.blockAt(at.blockX(), y, at.blockZ()).type())) {
      return Outcome.MISSED;
    }
    BlockStateRef soil = world.blockAt(at.blockX(), y, at.blockZ()).state();
    ItemRef tool = player.inventory().mainHand();
    int broken = 0;
    if (BreakWavePort.current().available()) {
      List<BlockRef> layer = new ArrayList<>();
      for (int x = minX; x < minX + width; x++) {
        for (int z = minZ; z < minZ + width; z++) {
          BlockRef block = world.blockAt(x, y, z);
          if (ExcavationSoftFall.isSoftGround(block.type()) && AdaptApi.scheduler().owns(block.location())
              && canBlockBreak(player, block.location())) {
            layer.add(block);
          }
        }
      }
      layer.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
      if (!layer.isEmpty() && BreakWavePort.current().start(player, layer, new BreakWaveSpec(2, 1,
          (BlockRef block) -> block.breakNaturally(tool), null))) {
        broken = layer.size();
      }
    }
    boolean waved = broken > 0;
    for (int x = minX; !waved && x < minX + width; x++) {
      for (int z = minZ; z < minZ + width; z++) {
        BlockRef block = world.blockAt(x, y, z);
        if (ExcavationSoftFall.isSoftGround(block.type()) && AdaptApi.scheduler().owns(block.location())
            && canBlockBreak(player, block.location())
            && block.breakNaturally(tool)) {
          broken++;
        }
      }
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    Loc crater = new Loc(world, at.x(), y + 0.5D, at.z());
    cue(crater, FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .burst(Particles.POOF, 10, width * 0.5D)
        .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.7F));
    hurl(player, crater, soil, use.level());
    return Outcome.INSTANT;
  }

  private void hurl(PlayerRef player, Loc crater, BlockStateRef soil, int level) {
    int clods = byLevel(getConfig().clodsByLevel, level);
    UUID owner = player.uuid();
    List<LivingRef> targets = RiftArrivals.nearest(crater, getConfig().clodRange, clods, LivingRef.class,
        (LivingRef living) -> !living.uuid().equals(owner) && !owner.equals(living.tameOwner())
            && canDamageTarget(player, living));
    if (targets.isEmpty()) {
      return;
    }
    for (int index = 0; index < targets.size(); index++) {
      LivingRef target = targets.get(index);
      int landed = (clods / targets.size()) + (index < clods % targets.size() ? 1 : 0);
      Loc aim = target.location().add(0D, target.height() * 0.5D, 0D);
      double total = landed * getConfig().clodDamage;
      double damage = target instanceof PlayerRef ? Math.min(total, byLevel(getConfig().playerDamageCapByLevel, level)) : total;
      if (ThrownPort.current().available() && throwClod(player, crater, soil, target, aim, damage)) {
        continue;
      }
      cue(crater, new FxCue(CLOD, RiftCues.path(crater, aim)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> RiftCues.clodRig(this, crater, aim, player));
      impact(player, target, damage);
    }
  }

  private void impact(PlayerRef player, LivingRef target, double damage) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (damage > 0D && player.isOnline() && target.isValid() && !target.isDead()
          && !player.uuid().equals(target.tameOwner()) && canDamageTarget(player, target)) {
        AbilityDamage.deal(target, damage, player);
      }
    });
  }

  /** A real soil clod arcing from the crater into the mob, dealing the hit where it lands on it. */
  private boolean throwClod(PlayerRef player, Loc crater, BlockStateRef soil, LivingRef target, Loc aim, double damage) {
    Vec3 travel = aim.position().subtract(crater.position());
    double ticks = Math.max(6D, Math.min(18D, travel.length() * 1.5D));
    Vec3 velocity = new Vec3(travel.x() / ticks, (travel.y() / ticks) + (0.5D * CLOD_GRAVITY * ticks), travel.z() / ticks);
    UUID targetId = target.uuid();
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .gravity(CLOD_GRAVITY)
        .drag(0D)
        .spin(25D)
        .lifetimeTicks((int) ticks + 20)
        .onHit((ThrownHit hit) -> {
          hit.thrown().remove();
          boolean struck = hit.entity() != null && targetId.equals(hit.entity().uuid());
          if (struck || (target.isValid() && hit.at().sameWorld(target.location())
              && hit.at().distanceSquared(target.location()) <= 2.25D)) {
            impact(player, target, damage);
          }
        })
        .build();
    return ThrownPort.current().throwBlock(player, soil, crater.add(0D, 0.6D, 0D), velocity, spec).isPresent();
  }

  @ConfigDescription("A pearl landing on soft ground blows out a hollow under you and hurls the soil at mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the hollow in blocks at levels 1, 2 and 3.", impact = "Higher values blow out more ground.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Clods thrown at levels 1, 2 and 3, shared among the nearest mobs.", impact = "Higher values hit harder in total.")
    int[] clodsByLevel = {4, 6, 9};
    @ConfigDoc(value = "Damage of one clod; the clods that hit one mob land as one hit.", impact = "Higher values make each clod hurt more.")
    double clodDamage = 3D;
    @ConfigDoc(value = "Maximum combined clod damage to one player at each level.", impact = "Higher values make direct player hits more dangerous.")
    double[] playerDamageCapByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Blocks from the hollow within which mobs are hit.", impact = "Higher values reach mobs farther away.")
    double clodRange = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8000L, 5000L};
    }
  }
}
