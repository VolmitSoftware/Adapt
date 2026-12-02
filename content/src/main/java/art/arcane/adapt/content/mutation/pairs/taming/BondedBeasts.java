package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Creatures the game cannot tame, such as hoglins, axolotls and turtles, bonded to a player through their entity data
 * by the abilities that let Wild Empathy reach them. A bonded creature follows its player; it is not a vanilla pet.
 * Where declared content is registered the bond is a follow-owner goal in the creature's own AI and a collar layer, in
 * place of the path nudges, with a defend-owner target goal that turns them on what hurts or is hit by their player.
 */
final class BondedBeasts {
  private static final DataKey<UUID> OWNER = DataKey.adapt("taming_bonded_owner", DataCodecs.UUID_STRING);
  private static final Id FOLLOW = Id.adapt("taming/bonded_follow");
  private static final Id DEFEND = Id.adapt("taming/bonded_defend");
  private static final int FOLLOW_PRIORITY = 6;
  private static final int DEFEND_PRIORITY = 2;
  private static final long THREAT_MILLIS = 10_000L;
  private static final Map<UUID, Threat> THREATS = new ConcurrentHashMap<>();
  private static final Rgb COLLAR = Rgb.of(0xC0503A);

  private BondedBeasts() {
  }

  /** The player the creature is bonded to, or null. */
  static @Nullable UUID owner(EntityRef entity) {
    return entity.data().get(OWNER);
  }

  static void bond(EntityRef entity, PlayerRef owner) {
    entity.data().set(OWNER, owner.uuid());
    PetFx.collar(entity, COLLAR);
  }

  /** The player's living bonded creatures of {@code types} within {@code radius}. */
  static List<MobRef> near(PlayerRef owner, double radius, Set<Id> types) {
    List<MobRef> bonded = new ArrayList<>();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && types.contains(entity.type()) && mob.isValid() && !mob.isDead()
          && owner.uuid().equals(owner(entity))) {
        bonded.add(mob);
      }
    }
    return bonded;
  }

  /** Walks each bonded creature farther than {@code gap} toward its owner. */
  static void follow(PlayerRef owner, List<MobRef> bonded, double gap, double speed) {
    for (MobRef mob : bonded) {
      if (GuardFx.registered()) {
        install(mob, owner.uuid(), gap, speed);
        continue;
      }
      if (mob.target() == null && mob.location().sameWorld(owner.location())
          && mob.location().distanceSquared(owner.location()) > gap * gap) {
        mob.pathTo(owner.location(), speed);
      }
    }
  }

  /**
   * Turns the player's bonded creatures on {@code target}: where goals install, their defend-owner goal takes it up on
   * its next AI tick; elsewhere each is pointed at it directly.
   */
  static void defend(PlayerRef owner, LivingRef target, List<MobRef> bonded) {
    if (GuardFx.registered()) {
      THREATS.put(owner.uuid(), new Threat(target, System.currentTimeMillis() + THREAT_MILLIS));
      return;
    }
    for (MobRef mob : bonded) {
      if (mob != target) {
        mob.setTarget(target);
      }
    }
  }

  private static void install(MobRef mob, UUID ownerId, double gap, double speed) {
    MobGoalsRef goals = mob.goals();
    if (goals == null || goals.has(FOLLOW)) {
      return;
    }
    PetFx.collar(mob, COLLAR);
    goals.add(FOLLOW_PRIORITY, new Follow(mob, ownerId, gap, speed));
    goals.add(DEFEND_PRIORITY, new Defend(mob, ownerId));
  }

  private record Threat(LivingRef target, long until) {
  }

  /** Takes up the last creature that hurt or was hit by the player, for as long as it lives and stays near. */
  private record Defend(MobRef mob, UUID ownerId) implements AdaptGoal {
    @Override
    public Id key() {
      return DEFEND;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.TARGET);
    }

    @Override
    public boolean shouldActivate() {
      LivingRef threat = threat();
      return threat != null && (mob.target() == null || !threat.uuid().equals(mob.target().uuid()));
    }

    @Override
    public boolean shouldStayActive() {
      LivingRef threat = threat();
      return threat != null && mob.target() != null && threat.uuid().equals(mob.target().uuid());
    }

    @Override
    public void start() {
      LivingRef threat = threat();
      if (threat != null) {
        mob.setTarget(threat);
      }
    }

    private @Nullable LivingRef threat() {
      Threat threat = THREATS.get(ownerId);
      if (threat == null || threat.until() < System.currentTimeMillis() || !ownerId.equals(BondedBeasts.owner(mob))) {
        return null;
      }
      LivingRef target = threat.target();
      if (!target.isValid() || target.isDead() || target.uuid().equals(mob.uuid()) || ownerId.equals(target.uuid())
          || !target.location().sameWorld(mob.location()) || target.location().distanceSquared(mob.location()) > 1024D) {
        return null;
      }
      return target;
    }
  }

  /** Walks the creature back to its player while it has no target and stands farther than the gap. */
  private record Follow(MobRef mob, UUID ownerId, double gap, double speed) implements AdaptGoal {
    @Override
    public Id key() {
      return FOLLOW;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.MOVE, GoalFlag.LOOK);
    }

    @Override
    public boolean shouldActivate() {
      PlayerRef owner = owner();
      return owner != null && mob.target() == null && ownerId.equals(BondedBeasts.owner(mob))
          && mob.location().sameWorld(owner.location()) && mob.location().distanceSquared(owner.location()) > gap * gap;
    }

    @Override
    public void tick() {
      PlayerRef owner = owner();
      if (owner != null) {
        mob.pathTo(owner.location(), speed);
      }
    }

    @Override
    public void stop() {
      mob.stopPathing();
    }

    private @Nullable PlayerRef owner() {
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      return owner != null && owner.isOnline() ? owner : null;
    }
  }
}
