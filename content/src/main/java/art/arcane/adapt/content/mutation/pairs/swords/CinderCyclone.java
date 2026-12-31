package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.sword.SwordsCrimsonCyclone;

/**
 * Swords leading Nether, first ability: the Crimson Cyclone slash leaves the ground around its target burning for a
 * moment, and your own cinders never burn you.
 */
public final class CinderCyclone extends PairAbility<CinderCyclone.Config> {
  private static final Id FIRE = Id.minecraft("fire");
  private static final Id AIR = Id.minecraft("air");

  private final LungeHelpers.SlashClock slashes = new LungeHelpers.SlashClock();
  private final Map<Cinder, Burn> cinders = new ConcurrentHashMap<>();

  public CinderCyclone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && slashes.released(e, attacker)) {
      fire(attacker, combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (cinders.isEmpty() || (e.cause() != DamageCause.FIRE && e.cause() != DamageCause.FIRE_TICK)
        || !(e.entity() instanceof PlayerRef player) || !standsInOwnCinders(player)) {
      return;
    }
    e.setCancelled(true);
    player.setFireTicks(0);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slashes.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long burnMillis = byLevel(getConfig().burnMillisByLevel, use.level());
    long until = System.currentTimeMillis() + burnMillis;
    int placed = 0;
    for (BlockRef spot : spots(target.location(), SwordsKit.cycloneRadius(player))) {
      if (placed >= getConfig().maxCinders) {
        break;
      }
      if (!canBlockPlace(player, spot.location())) {
        continue;
      }
      spot.setType(FIRE, false);
      Cinder cinder = new Cinder(spot.world().uid(), spot.pos());
      cinders.put(cinder, new Burn(player.uuid(), until));
      AdaptApi.scheduler().runAt(spot.location(), () -> putOut(spot, cinder), Math.max(1L, burnMillis / 50L));
      placed++;
    }
    if (placed == 0) {
      return Outcome.MISSED;
    }
    cue(target.location(), SwordsCrimsonCyclone.cycloneCue(Math.max(1D, SwordsKit.cycloneRadius(player)), 1), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      GearRigs.crown(this, target.location(), 0.5D, Math.max(1D, SwordsKit.cycloneRadius(player)), 0.8D, GearRigs.FIRE, 12, FxKind.AESTHETIC, player,
          GearRigs.FALLBACK);
      fx.sound(Sounds.ITEM_FIRECHARGE_USE, 0.6F, 1.1F);
    });
    return Outcome.INSTANT;
  }

  private void putOut(BlockRef spot, Cinder cinder) {
    cinders.remove(cinder);
    if (FIRE.equals(spot.type())) {
      spot.setType(AIR, false);
    }
  }

  private boolean standsInOwnCinders(PlayerRef player) {
    long now = System.currentTimeMillis();
    Loc at = player.location();
    UUID world = at.world().uid();
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        Burn burn = cinders.get(new Cinder(world, new BlockPos(at.blockX() + dx, at.blockY(), at.blockZ() + dz)));
        if (burn != null && burn.until() >= now && burn.owner().equals(player.uuid())) {
          return true;
        }
      }
    }
    return false;
  }

  /** Empty spots with firm ground below within {@code radius} of {@code center}, in random order. */
  static List<BlockRef> spots(Loc center, double radius) {
    WorldRef world = center.world();
    int reach = (int) Math.ceil(Math.min(6D, Math.max(1D, radius)));
    double reachSquared = radius * radius;
    List<BlockRef> spots = new ArrayList<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        if ((dx * dx) + (dz * dz) > reachSquared) {
          continue;
        }
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef spot = world.blockAt(center.blockX() + dx, center.blockY() + dy, center.blockZ() + dz);
          if (spot.isAir() && spot.relative(0, -1, 0).isSolid()) {
            spots.add(spot);
            break;
          }
        }
      }
    }
    Collections.shuffle(spots);
    return spots;
  }

  private record Cinder(UUID world, BlockPos pos) {
  }

  private record Burn(UUID owner, long until) {
  }

  @ConfigDescription("The crimson slash leaves the ground around its target burning for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the ground burns at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the flames up longer.")
    long[] burnMillisByLevel = {2000L, 3500L, 5000L};
    @ConfigDoc(value = "Most fire blocks one slash lights.", impact = "Higher values set more of the ground alight.")
    int maxCinders = 12;
  }
}
