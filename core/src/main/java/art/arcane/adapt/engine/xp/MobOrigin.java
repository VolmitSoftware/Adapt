package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.minion.MinionIdentity;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.volmlib.util.math.M;

import java.util.Set;

/**
 * Remembers mobs a farm can produce on demand (spawners, trial spawners, eggs, buckets, breeding, portal and golem farms, built
 * withers, potion and reinforcement spawns, and anything converted or split from such a mob) so kill rewards can skip them
 * unless {@code rewardSpawnedMobKills} is on.
 */
public final class MobOrigin {
  private static final DataKey<Byte> FARMED_KEY = DataKey.adapt("xp-farmed-mob", DataCodecs.BYTE);
  private static final Set<CreatureSpawnEvent.Reason> FARMED_REASONS = Set.of(CreatureSpawnEvent.Reason.SPAWNER,
      CreatureSpawnEvent.Reason.TRIAL_SPAWNER, CreatureSpawnEvent.Reason.SPAWNER_EGG, CreatureSpawnEvent.Reason.DISPENSE_EGG,
      CreatureSpawnEvent.Reason.EGG, CreatureSpawnEvent.Reason.BUCKET, CreatureSpawnEvent.Reason.BREEDING, CreatureSpawnEvent.Reason.NETHER_PORTAL,
      CreatureSpawnEvent.Reason.VILLAGE_DEFENSE, CreatureSpawnEvent.Reason.BUILD_IRONGOLEM,
      CreatureSpawnEvent.Reason.BUILD_SNOWMAN, CreatureSpawnEvent.Reason.BUILD_WITHER, CreatureSpawnEvent.Reason.ENDER_PEARL,
      CreatureSpawnEvent.Reason.DUPLICATION, CreatureSpawnEvent.Reason.COMMAND, CreatureSpawnEvent.Reason.POTION_EFFECT,
      CreatureSpawnEvent.Reason.REINFORCEMENTS,
      // Mod loaders cannot tell Infestation silverfish from infested-block silverfish, so both count.
      CreatureSpawnEvent.Reason.SILVERFISH_BLOCK);
  private static final PlayerKillLedger PLAYER_KILLS = new PlayerKillLedger();

  private MobOrigin() {
  }

  public static void record(EntityRef entity, CreatureSpawnEvent.Reason reason) {
    if (isFarmedReason(reason)) {
      entity.data().set(FARMED_KEY, (byte) 1);
    }
  }

  /** A mob converted or split from a farmed one stays farmed. */
  public static void inherit(EntityRef entity, EntityRef source) {
    if (source.data().has(FARMED_KEY)) {
      entity.data().set(FARMED_KEY, (byte) 1);
    }
  }

  public static boolean isFarmedReason(CreatureSpawnEvent.Reason reason) {
    return FARMED_REASONS.contains(reason);
  }

  /** True when the mob came from a farmable source and neither the config nor {@code tuning} pays for such kills. */
  public static boolean isFarmed(XpTuning tuning, EntityRef entity) {
    return tuning.protects(XpProtection.SPAWNED_MOBS) && !AdaptConfig.get().isRewardSpawnedMobKills()
        && entity.data().has(FARMED_KEY);
  }

  /**
   * True when killing the victim may pay a kill reward: not farmed, not a minion or grave mob, not the killer's pet, and
   * for a dead player victim, the first death of that player this killer is paid for within the kill window.
   */
  public static boolean paysKillReward(XpTuning tuning, PlayerRef killer, EntityRef victim) {
    if (isFarmed(tuning, victim) || MinionIdentity.isMinion(victim) || CombatXp.isGraveMob(victim)
        || killer.uuid().equals(victim.tameOwner())) {
      return false;
    }
    return !(victim instanceof PlayerRef) || !victim.isDead() || !tuning.protects(XpProtection.COMBAT_BUDGET)
        || PLAYER_KILLS.claim(killer.uuid(), victim.uuid(), M.ms());
  }
}
