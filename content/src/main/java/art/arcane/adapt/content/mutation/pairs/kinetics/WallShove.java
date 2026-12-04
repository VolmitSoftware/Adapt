package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Kinetics leading Architect, third ability: a Dead Zone shove into a wall you built slams the attacker into it. */
public final class WallShove extends PairAbility<WallShove.Config> {
  private static final Id CUE_SLAM = Id.adapt("kinetics/wall_shove");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_PLACED = 2048;
  private static final int[] CHECK_TICKS = {3, 6, 9};
  private final Map<Placement, UUID> placed = Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75F, false) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<Placement, UUID> eldest) {
      return size() > MAX_PLACED;
    }
  });

  public WallShove(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud_bricks"));
    requires(KineticsDeadZone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 2), 2);
  }

  @Override
  public void unregister() {
    placed.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.put(Placement.of(e.block()), e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !ItemKinds.isSpear(p.inventory().mainHand())) {
      return;
    }
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    int zoneLevel = KineticsKit.learned(KineticsDeadZone.ID, p);
    if (zone != null && zoneLevel > 0 && p.location().distance(attacker.location()) <= zone.getDeadZoneRange(zoneLevel)) {
      for (int ticks : CHECK_TICKS) {
        AdaptApi.scheduler().runEntity(attacker, () -> {
          if (attacker.isValid() && !attacker.isDead() && againstWall(p, attacker)) {
            fire(p, attacker, attacker.location(), false);
          }
        }, ticks);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    target.damage(byLevel(getConfig().damageByLevel, use.level()), use.player());
    target.addEffect(EffectInstance.of(SLOWNESS, byLevel(getConfig().slowTicksByLevel, use.level()), 1));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), KineticsKit.cue(CUE_SLAM, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 8, 0.3D)
        .sound(Sounds.BLOCK_STONE_HIT, 1F, 0.6F));
    return Outcome.INSTANT;
  }

  private boolean againstWall(PlayerRef p, LivingRef target) {
    BlockRef feet = target.world().blockAt(target.location());
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        for (int dy = 0; dy <= 1; dy++) {
          BlockRef block = feet.relative(dx, dy, dz);
          if ((dx != 0 || dz != 0) && block.isSolid() && p.uuid().equals(placed.get(Placement.of(block)))) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private record Placement(UUID world, BlockPos pos) {
    static Placement of(BlockRef block) {
      return new Placement(block.world().uid(), block.pos());
    }
  }

  @ConfigDescription("A Dead Zone shove that drives an attacker into a wall you built slams it into the wall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the slam deals at levels 1, 2 and 3.", impact = "Higher values make walls hurt more.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Slowness after the slam at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the attacker slow longer.")
    int[] slowTicksByLevel = {10, 15, 20};

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
