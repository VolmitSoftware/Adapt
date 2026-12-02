package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ranged leading Excavation, third ability: an arrow that strikes soft ground, every bounce of a Ricochet Bolt arrow
 * included, throws up a clod, as Clod Hurler flings one, at the nearest hostile mob. Mutating Ranged trades Ricochet
 * Bolt for Trueflight, so the clods do not wait for a bounce.
 */
public final class SprayRicochet extends PairAbility<SprayRicochet.Config> {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final ProjectileMemo<Double> CLODS = ProjectileMemo.create();

  public SprayRicochet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().clodsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !ExcavationSoftFall.isSoftGround(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Double damage = CLODS.get(e.damager());
    if (damage != null && !e.isCancelled()) {
      CLODS.remove(e.damager());
      e.setDamage(Math.max(e.damage(), damage));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    Loc from = e.hitBlock().center().add(0D, 0.8D, 0D);
    double reach = getConfig().reach;
    List<LivingRef> hostiles = new ArrayList<>();
    for (EntityRef entity : from.world().nearbyEntities(from.position(), reach, reach, reach)) {
      if (entity instanceof LivingRef living && living.has(EntityTrait.MONSTER) && !living.isDead() && canDamageTarget(player, living)) {
        hostiles.add(living);
      }
    }
    if (hostiles.isEmpty()) {
      return Outcome.MISSED;
    }
    hostiles.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(from)));
    LivingRef target = hostiles.get(0);
    double damage = getConfig().clodDamage * byLevel(getConfig().damageShareByLevel, use.level());
    Id block = e.hitBlock().type();
    int clods = byLevel(getConfig().clodsByLevel, use.level());
    for (int i = 0; i < clods; i++) {
      Vec3 aim = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(from.position());
      Vec3 velocity = aim.normalize().multiply(getConfig().clodSpeed).add(0D, 0.05D * aim.length() / getConfig().clodSpeed, 0D);
      if (throwClod(player, block, from, velocity, damage)) {
        continue;
      }
      from.world().spawn(SNOWBALL, from, (EntityRef spawned) -> {
        if (spawned instanceof ProjectileRef clod) {
          clod.setShooter(player);
          clod.setItem(AdaptApi.platform().host().items().create(block, 1));
          clod.setVelocity(velocity);
          CLODS.set(clod, damage);
        }
      });
    }
    cue(from, new FxCue(RangedPairCues.SPRAY_RICOCHET, FxArgs.builder().id("block", block).vector("direction", target.location().position().subtract(from.position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.POOF, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** Cuts the clod from the struck ground as a thrown block with a real arc, spin and impact. */
  private static boolean throwClod(PlayerRef player, Id block, Loc from, Vec3 velocity, double damage) {
    ThrownPort thrown = ThrownPort.current();
    BlockStateRef state = thrown.available() ? AdaptApi.platform().host().items().blockState(block) : null;
    if (state == null) {
      return false;
    }
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .spin(15D)
        .damage(damage)
        .onHit((ThrownHit hit) -> hit.thrown().remove())
        .build();
    return thrown.throwBlock(player, state, from, velocity, spec).isPresent();
  }

  @ConfigDescription("An arrow striking soft ground flings a clod at the nearest hostile mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Clods each bounce throws at levels 1, 2 and 3.", impact = "Higher values throw more clods.")
    int[] clodsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Share of a normal clod's damage each clod deals at levels 1, 2 and 3.", impact = "Higher values make clods hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage of a normal clod.", impact = "Higher values make every clod hit harder.")
    double clodDamage = 4D;
    @ConfigDoc(value = "Blocks around the bounce searched for a hostile mob.", impact = "Higher values find targets farther away.")
    double reach = 12D;
    @ConfigDoc(value = "Speed of a clod, in blocks per tick.", impact = "Higher values reach targets faster.")
    double clodSpeed = 1.2D;
  }
}
