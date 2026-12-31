package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Blocking, third ability: keep digging under fire. For a moment after each shovel dig of natural
 * soft ground, with a shield in the off hand, every projectile from any side and the first melee hit are blocked as if
 * the shield were raised.
 */
public final class DugIn extends PairAbility<DugIn.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  /** An open window: the tick it closes, whether its melee block is spent, and the dig that opened it. */
  private static final class Window {
    private long endsAt;
    private boolean meleeSpent;
    private Id block;
    private BlockStateRef state;
  }

  public DugIn(MutationSlot slot) {
    super(slot, Config.class, SHIELD);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !Digging.naturalSwing(e) || Mutations.farmed(e.block())
        || !BlockingShields.isShield(player.inventory().offHand())) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Window window = windows.computeIfAbsent(player.uuid(), (UUID id) -> new Window());
    if (window.endsAt <= now) {
      window.meleeSpent = false;
    }
    window.endsAt = now + Math.max(1L, byLevel(getConfig().windowMillisByLevel, level) / 50L);
    window.block = e.block().type();
    window.state = e.block().state();
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || player.isBlocking() || getActiveLevel(player) <= 0) {
      return;
    }
    Window window = windows.get(player.uuid());
    boolean shot = e.damager() instanceof ProjectileRef;
    if (window == null || window.endsAt <= AdaptApi.clock().tick() || !BlockingShields.isShield(player.inventory().offHand())
        || (!shot && (!(e.damager() instanceof LivingRef) || window.meleeSpent))) {
      return;
    }
    if (fire(player, null, player.location(), false, e) && !shot) {
      window.meleeSpent = true;
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !ShieldAbility.Guard.takeOnShield(this, player, e.damage())) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    Window window = windows.get(player.uuid());
    Vec3 shot = toward(player, e.damager());
    Id block = window == null || window.block == null ? Id.minecraft("dirt") : window.block;
    BlockStateRef state = window == null ? null : window.state;
    Vec3 side = FxAnchors.shield(player, Hand.OFF_HAND).position().subtract(player.location().position());
    ExcavationFidelity.cue(this, player, "dug_in", FxArgs.builder().vector("shot", shot).id("block", block).build(),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> {
          if (state != null) {
            fx.particle(Particles.blockCrack(state), 5, side.x(), 0.1D, side.z(), 0.15D, 0.05D);
          }
          fx.particle(Particles.itemCrack(AdaptApi.platform().host().items().create(SHIELD, 1)), 3, side.x(), side.y(),
              side.z(), 0.1D, 0.05D).sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1F);
        });
    return Outcome.QUIET;
  }

  /** The level way from {@code player} toward where the hit came from: its shooter or attacker, else back along its flight. */
  private static Vec3 toward(PlayerRef player, EntityRef damager) {
    EntityRef source = damager instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : damager;
    Vec3 flat = source.location().position().subtract(player.location().position()).withY(0D);
    if (flat.lengthSquared() >= 1.0E-6D) {
      return flat;
    }
    return damager instanceof ProjectileRef shot ? shot.velocity().multiply(-1D).withY(0D) : Vec3.fromRotation(player.location().yaw(), 0F);
  }

  @ConfigDescription("After a shovel dig of natural soft ground, with a shield in the off hand, projectiles from any side and the first melee hit are blocked.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds after each dig that the shield guards from every side at levels 1, 2 and 3.", impact = "Higher values keep you covered through longer pauses.")
    long[] windowMillisByLevel = {2000L, 3000L, 4000L};
  }
}
