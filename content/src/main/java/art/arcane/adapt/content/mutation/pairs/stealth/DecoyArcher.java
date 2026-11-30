package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Ranged, first ability: your Shadow Decoy shoots arrows from your inventory at the mobs it draws, as
 * your own shots, so your Ranged adaptations ride on them. Arrows that miss come back to you.
 */
public final class DecoyArcher extends PairAbility<DecoyArcher.Config> {
  private static final Id ARROW = Id.minecraft("arrow");

  private final DecoyWatch watch = new DecoyWatch();
  private final Map<UUID, UUID> shots = new ConcurrentHashMap<>();

  public DecoyArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shotMillisByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && player.inventory().contains(ARROW, 1)) {
      fire(player, null, decoy.location(), false, decoy);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    UUID owner = shots.remove(e.projectile().uuid());
    PlayerRef player = StealthKit.online(owner);
    if (player == null || e.hitEntity() != null) {
      return;
    }
    e.projectile().remove();
    for (ItemRef left : player.inventory().addItem(AdaptApi.platform().host().items().create(ARROW))) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef decoy = context(EntityRef.class);
    if (decoy == null) {
      return Outcome.MISSED;
    }
    int every = (int) Math.max(1L, byLevel(getConfig().shotMillisByLevel, use.level()) / 50L);
    volley(use.player(), decoy, byLevel(getConfig().arrowsByLevel, use.level()), every);
    return Outcome.lasting(decoy, every * byLevel(getConfig().arrowsByLevel, use.level()));
  }

  private void volley(PlayerRef owner, EntityRef decoy, int left, int every) {
    EntityRef standing = StealthKit.decoy(owner);
    if (left <= 0 || standing == null || !standing.uuid().equals(decoy.uuid()) || !owner.isOnline()) {
      return;
    }
    LivingRef mark = drawn(decoy);
    int remaining = left;
    if (mark != null && owner.inventory().contains(ARROW, 1) && shoot(owner, decoy, mark)) {
      remaining--;
    }
    int next = remaining;
    AdaptApi.scheduler().runEntity(decoy, () -> volley(owner, decoy, next, every), every);
  }

  private @Nullable LivingRef drawn(EntityRef decoy) {
    for (EntityRef entity : StealthCore.nearbyEntities(decoy.location(), getConfig().range,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      LivingRef target = ((MobRef) entity).target();
      if (target != null && target.uuid().equals(decoy.uuid()) && !((MobRef) entity).isDead()) {
        return (LivingRef) entity;
      }
    }
    return null;
  }

  private boolean shoot(PlayerRef owner, EntityRef decoy, LivingRef mark) {
    Loc from = decoy.location().add(0, 1.5D, 0);
    Vec3 aim = mark.eyeLocation().position().subtract(from.position());
    if (aim.lengthSquared() < 1.0E-4D || owner.inventory().removeItem(ARROW, 1) < 1) {
      return false;
    }
    Vec3 direction = aim.normalize();
    Loc launch = from.add(direction.x(), direction.y(), direction.z());
    EntityRef spawned = from.world().spawn(ARROW, launch, (EntityRef arrow) -> {
      if (arrow instanceof ProjectileRef projectile) {
        projectile.setShooter(owner);
        projectile.setCanPickup(false);
      }
    });
    if (spawned == null) {
      owner.inventory().addItem(AdaptApi.platform().host().items().create(ARROW));
      return false;
    }
    spawned.setVelocity(direction.multiply(getConfig().arrowSpeed));
    shots.put(spawned.uuid(), owner.uuid());
    fx(from, FxPriority.COMBAT, FxKind.AESTHETIC, owner).burst(Particles.CRIT, 3, 0.1D);
    return true;
  }

  @Override
  public void unregister() {
    watch.clear();
    shots.clear();
    super.unregister();
  }

  @ConfigDescription("Your decoy shoots your arrows at the mobs it draws; misses come back to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between the decoy's shots at levels 1, 2 and 3, in milliseconds.", impact = "Lower values shoot faster.")
    long[] shotMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Most arrows the decoy shoots at levels 1, 2 and 3.", impact = "Higher values shoot more of your arrows.")
    int[] arrowsByLevel = {3, 5, 8};
    @ConfigDoc(value = "Reach in blocks of the mobs the decoy shoots at.", impact = "Higher values shoot farther mobs.")
    double range = 16D;
    @ConfigDoc(value = "Arrow speed in blocks per tick.", impact = "Higher values hit harder and farther.")
    double arrowSpeed = 2.5D;
  }
}
