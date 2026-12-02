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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Blocking leading Ranged, second ability: a parried shot flies back at its shooter, and when it lands it pins its
 * target, as Pinning Shot does, and bounces on to nearby enemies, as Ricochet Bolt does.
 */
public final class RicochetMirror extends ShieldAbility<RicochetMirror.Config> {
  private static final double HOMING_DEGREES = 45D;
  private static final DataKey<Integer> BOUNCES = DataKey.adapt("ricochet-mirror-bounces", DataCodecs.INT);
  private final BlockingMirror mirror = new BlockingMirror(this, "ricochet-mirror-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));

  public RicochetMirror(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"), Hook.PARRY);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bouncesByLevel, level), 0), 1);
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
    shot.data().set(BOUNCES, byLevel(getConfig().bouncesByLevel, use.level()));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot) || !(shot.shooter() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef struck) || struck.uuid().equals(p.uuid()) || !shot.data().hasAny(BOUNCES.id())) {
      return;
    }
    int bounces = shot.data().getOrDefault(BOUNCES, 0);
    shot.data().remove(BOUNCES.id());
    pin(struck);
    double damage = e.damage() * getConfig().bounceShare;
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
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().pinTicks);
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

  @ConfigDescription("A parried shot flies back, pins what it hits and bounces on to nearby enemies.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enemies the sent-back shot bounces on to at levels 1, 2 and 3.", impact = "Higher values hit more of the crowd.")
    int[] bouncesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the shot's damage each bounce deals.", impact = "Higher values make bounces hurt more.")
    double bounceShare = 0.5D;
    @ConfigDoc(value = "Blocks a bounce reaches to the next enemy.", impact = "Higher values bounce farther.")
    double bounceRadius = 6D;
    @ConfigDoc(value = "Ticks a struck enemy is pinned in place.", impact = "Higher values pin longer.")
    int pinTicks = 30;
  }
}
