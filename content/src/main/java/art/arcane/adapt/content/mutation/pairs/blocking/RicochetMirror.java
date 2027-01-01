package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedShots;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Blocking leading Ranged, second ability: any shot your shield sends back, a parry, Mirror Guard or a Pavise Draw
 * block, flies as a Stormshot arrow. It pierces its shooter, roots every mob it hits and bounces on through the pack. A
 * player shooter is hit once by the plain return, with no bounce and no root.
 */
public final class RicochetMirror extends ShieldAbility<RicochetMirror.Config> {
  private static final double HOMING_DEGREES = 45D;
  /** Blocks per tick an arrow or trident loses in height each tick. */
  private static final double ARROW_GRAVITY = 0.05D;
  private static final DataKey<Integer> BOUNCES = DataKey.adapt("ricochet-mirror-bounces", DataCodecs.INT);
  private static final ProjectileMemo<LivingRef> ARCHER = ProjectileMemo.create();
  private final BlockingMirror mirror = new BlockingMirror(this, "ricochet-mirror-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));

  public RicochetMirror(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"), Hook.PARRY);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
    BlockingMirror.onReflect(getId(), this::reflected);
  }

  @Override
  public void unregister() {
    BlockingMirror.onReflect(getId(), null);
    mirror.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedBonusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().pierceByLevel, level), 2);
    statLore(v, byLevel(getConfig().bouncesByLevel, level), 3);
    statLore(v, Format.duration(getConfig().rootTicks * 50L, 1), 4);
  }

  /** Remembers who fired a shot that is about to reach the defender's shield, before any mirror sends it back. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && e.damager() instanceof ProjectileRef shot
        && shot.shooter() instanceof LivingRef archer && getActiveLevel(defender) > 0) {
      ARCHER.set(shot, archer);
    }
  }

  /** A shot any mirror of the defender just sent back: Stormshot speed, pierce and damage, and the bounces to come. */
  private void reflected(PlayerRef defender, ProjectileRef shot) {
    int level = getActiveLevel(defender);
    if (level <= 0 || !usable() || ARCHER.get(shot) instanceof PlayerRef || shot.data().hasAny(BOUNCES.id())
        || !ShotFilter.projectile(getConfig().projectiles, shot)) {
      return;
    }
    RangedShots.quicken(shot, byLevel(getConfig().speedBonusByLevel, level));
    if (!BoltPort.current().available()) {
      aimAtArcher(shot);
    }
    RangedShots.pierce(shot, byLevel(getConfig().pierceByLevel, level));
    new Stormshot.Carry(level, 0, null).apply(shot);
    shot.data().set(BOUNCES, byLevel(getConfig().bouncesByLevel, level));
    Fx.attachForClients(this, shot, new FxCue(RangedFidelity.CUE_STORMSHOT, FxArgs.builder().integer("level", level).build()),
        FxKind.AESTHETIC, defender);
    addStat(defender, "blocking.ricochet-mirror.shots-charged", 1);
  }

  /** Turned straight around, an arrow that came in on its drop would fall short of whoever shot it. */
  private static void aimAtArcher(ProjectileRef shot) {
    LivingRef archer = ARCHER.get(shot);
    Loc from = shot.location();
    if (archer == null || !archer.isValid() || archer.isDead() || !archer.location().sameWorld(from)) {
      return;
    }
    double speed = shot.velocity().length();
    Vec3 aim = archer.location().position().add(0D, archer.height() * 0.6D, 0D).subtract(from.position());
    double ticks = aim.length() / speed;
    double drop = ARROW_GRAVITY * ticks * (ticks + 1D) / 2D;
    shot.setVelocity(aim.add(0D, drop, 0D).normalize().multiply(speed));
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (hit.damager() instanceof ProjectileRef shot && !BlockingMirror.reflected(shot)) {
      fire(defender, attacker, null, false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot == null || !shot.isValid() || !mirror.accepting()
        || !mirror.reflect(use.player(), shot, new BlockingMirror.Shot(1D, 1D, 0L, 0.08D, 1.2D))) {
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot) || !(shot.shooter() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef struck) || struck.uuid().equals(p.uuid()) || !shot.data().hasAny(BOUNCES.id())) {
      return;
    }
    int bounces = shot.data().getOrDefault(BOUNCES, 0);
    if (struck instanceof PlayerRef) {
      shot.data().remove(BOUNCES.id());
      return;
    }
    shot.data().remove(BOUNCES.id());
    pin(struck);
    double damage = e.damage();
    if (ricochet(p, shot, struck, bounces, damage)) {
      return;
    }
    LivingRef from = struck;
    List<UUID> hit = new ArrayList<>(List.of(struck.uuid(), p.uuid()));
    for (int bounce = 0; bounce < bounces; bounce++) {
      LivingRef next = nearest(p, from, hit);
      if (next == null) {
        break;
      }
      hit.add(next.uuid());
      Loc to = next.location().add(0, 1D, 0);
      Loc start = from.location().add(0, 1D, 0);
      cue(start, new FxCue(BlockingDeclarations.CUE_RICOCHET, FxArgs.builder().vector("to", to.position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> GearRigs.streak(this, start, to.position(), GearRigs.STEEL, 0.07D, 6, FxKind.AESTHETIC, p,
          GearRigs.FALLBACK));
      LivingRef target = next;
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          AbilityDamage.deal(target, damage, p);
          pin(target);
        }
      });
      from = next;
    }
  }

  /**
   * Where bolts exist the same shot flies on as one bolt with a continuous trail, turning into each next target in
   * reach and pinning what it strikes; false where the bounces are dealt as lines.
   */
  private boolean ricochet(PlayerRef p, ProjectileRef shot, LivingRef struck, int bounces, double damage) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available() || bounces <= 0) {
      return false;
    }
    List<UUID> hit = new ArrayList<>(List.of(struck.uuid(), p.uuid()));
    LivingRef first = nearest(p, struck, hit);
    if (first == null) {
      return false;
    }
    hit.add(first.uuid());
    Bolt[] flying = new Bolt[1];
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.RICOCHET_BOLT).gravity(0D).bounces(bounces).pins()
        .damage(damage).trail(BlockingDeclarations.GUARD_SPARK).onHit((BoltHit bolted) -> {
          if (!(bolted.entity() instanceof LivingRef target) || bolted.last() || flying[0] == null) {
            return;
          }
          pin(target);
          LivingRef next = nearest(p, target, hit);
          if (next != null) {
            hit.add(next.uuid());
            flying[0].home(next, HOMING_DEGREES);
          }
        }).build();
    Optional<Bolt> bolt = bolts.adopt(shot, spec);
    if (bolt.isEmpty()) {
      return false;
    }
    flying[0] = bolt.get();
    flying[0].home(first, HOMING_DEGREES);
    return true;
  }

  private void pin(LivingRef target) {
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "pin", Attributes.MOVEMENT_SPEED, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().rootTicks);
  }

  private @Nullable LivingRef nearest(PlayerRef p, LivingRef from, List<UUID> skip) {
    double radius = getConfig().bounceRadius;
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef near : from.nearbyEntities(radius, radius, radius)) {
      if (near instanceof LivingRef living && !(near instanceof PlayerRef) && near.has(EntityTrait.ENEMY)
          && !skip.contains(near.uuid()) && canDamageTarget(p, living)) {
        double distance = near.location().distanceSquared(from.location());
        if (distance <= bestDistance) {
          bestDistance = distance;
          best = living;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Shots your shield sends back fly as Stormshot arrows that pierce, root mobs and bounce on through the pack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra launch speed of a sent-back shot at levels 1, 2 and 3.", impact = "Higher values return shots faster.")
    double[] speedBonusByLevel = {0.65D, 0.9D, 1.15D};
    @ConfigDoc(value = "Targets a sent-back shot pierces at levels 1, 2 and 3.", impact = "Higher values let it pass through more of the pack.")
    int[] pierceByLevel = {1, 2, 3};
    @ConfigDoc(value = "Further enemies the sent-back shot bounces on to at levels 1, 2 and 3.", impact = "Higher values hit more of the crowd.")
    int[] bouncesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Blocks a bounce reaches to the next enemy.", impact = "Higher values bounce farther.")
    double bounceRadius = 8D;
    @ConfigDoc(value = "Ticks a mob the shot strikes is rooted in place.", impact = "Higher values root longer.")
    int rootTicks = 30;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
