package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Mastery of Wither Skull Throw, Wither Resistance and Wither Harvest: a mob you withered spreads it when it dies. */
public final class Witherbound {
  public static final Id ID = Id.adapt("nether/witherbound");
  public static final List<Id> MEMBERS = List.of(NetherSkullYeet.ID, NetherWitherResist.ID, NetherWitherHarvest.ID);
  private static final Id WITHER = Id.minecraft("wither");

  private Witherbound() {
  }

  /** Notes that {@code p}'s skull struck {@code mob}, in {@code witheredBy} keyed by the mob. */
  static void mark(NetherSkullYeet skull, PlayerRef p, LivingRef mob, Map<UUID, UUID> witheredBy) {
    if (!(mob instanceof PlayerRef) && skull.getActiveLevel(p) > 0 && skull.mastery(p, ID)) {
      witheredBy.put(mob.uuid(), p.uuid());
    }
  }

  /**
   * Spreads the Wither of {@code dead}, when it dies still withered by a player who owns this Mastery, to the mobs
   * around it; those count as withered by the same player.
   */
  static void spread(NetherSkullYeet skull, LivingRef dead, Map<UUID, UUID> witheredBy) {
    UUID by = witheredBy.remove(dead.uuid());
    PlayerRef p = by == null ? null : AdaptApi.platform().host().player(by);
    EffectInstance wither = dead.effect(WITHER);
    if (p == null || !p.isOnline() || wither == null || skull.getActiveLevel(p) <= 0 || !skull.mastery(p, ID)) {
      return;
    }
    double radius = skull.getConfig().getWitherboundRadius();
    Vec3 center = dead.location().position();
    boolean sparePassive = skull.getConfig().isIgnorePassiveMobs();
    for (EntityRef entity : dead.world().entitiesIn(Box.around(center, radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef) && !candidate.isDead()
            && !candidate.uuid().equals(dead.uuid()))) {
      LivingRef mob = (LivingRef) entity;
      if (mob.location().position().distance(center) > radius || !skull.canDamageTarget(p, mob)
          || !AdaptationDamageTargets.allows(mob, sparePassive)) {
        continue;
      }
      mob.addEffect(EffectInstance.of(WITHER, wither.durationTicks(), wither.amplifier()));
      witheredBy.put(mob.uuid(), p.uuid());
    }
  }
}
