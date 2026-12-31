package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Ranged, first ability: stone a Tunnel Bore cuts can fly off as a shard at the nearest hostile, with
 * your Arrow Piercing carrying it into a second mob and Pinning Shot slowing what it hits.
 */
public final class StoneSplinters extends PairAbility<StoneSplinters.Config> {
  private static final Id PIERCING = Id.adapt("ranged/piercing");
  private static final Id PINNING = Id.adapt("ranged/pinning_shot");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public StoneSplinters(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    requires(PickaxeSignals.TUNNEL_BORE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1 / " + byLevel(getConfig().oneInByLevel, level), 1);
    statLore(v, getConfig().reach, 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.boreBreak(e)
        || ThreadLocalRandom.current().nextInt(Math.max(1, byLevel(getConfig().oneInByLevel, level))) != 0) {
      return;
    }
    LivingRef target = nearest(player, e.block().center(), getConfig().reach, null);
    if (target != null) {
      Loc from = e.block().center();
      PickaxeSignals.afterBore(player, () -> fire(player, target, from, false));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    Loc from = use.at();
    if (target == null || from == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean pinning = PickaxeSignals.active(PINNING, player) != null;
    strike(player, from, target, pinning);
    if (PickaxeSignals.active(PIERCING, player) != null) {
      LivingRef behind = nearest(player, target.location(), getConfig().pierceReach, target);
      if (behind != null) {
        strike(player, target.location().add(0, 1, 0), behind, pinning);
      }
    }
    return Outcome.INSTANT;
  }

  private boolean shard(PlayerRef player, Loc from, Loc to, LivingRef target, boolean pinning) {
    Vec3 path = to.position().subtract(from.position());
    if (path.lengthSquared() < 1.0E-6D) {
      return false;
    }
    BoltSpec.Builder spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .gravity(0.01D)
        .lifetimeTicks(40)
        .trail(AdaptParticles.ROCK_CHIP.type())
        .onHit((BoltHit hit) -> {
          if (hit.entity() != null && hit.entity().uuid().equals(target.uuid()) && target.isValid()) {
            target.damage(getConfig().damage, player);
            if (pinning) {
              target.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, 1));
            }
          }
        });
    if (pinning) {
      spec.pins();
    }
    return BoltPort.current().fire(player, from, path.normalize().multiply(1.8D), spec.build()).isPresent();
  }

  private void strike(PlayerRef player, Loc from, LivingRef target, boolean pinning) {
    Loc to = target.location().add(0, target.height() * 0.6D, 0);
    if (BoltPort.current().available() && shard(player, from, to, target, pinning)) {
      return;
    }
    TradeLooks.chips(this, from, to, null, 4, 8, FxKind.AESTHETIC, player);
    fx(from, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.ENTITY_ARROW_SHOOT, 0.5F, 1.4F);
    target.damage(getConfig().damage, player);
    if (pinning) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, 1));
    }
  }

  private @Nullable LivingRef nearest(PlayerRef player, Loc at, double reach, @Nullable EntityRef skip) {
    LivingRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (entity == skip || !(entity instanceof LivingRef living) || !entity.has(EntityTrait.MONSTER)
          || !entity.isValid() || entity.isDead() || !canPVE(player, entity)) {
        continue;
      }
      double distance = entity.location().distanceSquared(at);
      if (distance <= bestDistance) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Tunnel Bore's stone can fly off as a shard at the nearest hostile.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "One shard per this many bored blocks at levels 1, 2 and 3.", impact = "Lower values fire shards more often.")
    int[] oneInByLevel = {5, 3, 2};
    @ConfigDoc(value = "Blocks a shard flies to find a hostile.", impact = "Higher values hit mobs farther down the tunnel.")
    double reach = 16D;
    @ConfigDoc(value = "Damage of one shard.", impact = "Higher values make shards hit harder.")
    double damage = 3D;
    @ConfigDoc(value = "Blocks past the first target Arrow Piercing carries a shard.", impact = "Higher values pierce into mobs farther behind.")
    double pierceReach = 3D;
    @ConfigDoc(value = "Ticks of slowness Pinning Shot puts on a shard's target.", impact = "Higher values pin mobs longer.")
    int pinTicks = 40;
  }
}
