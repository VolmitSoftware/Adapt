package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** {@link SignatureBench} for Hunter leading one partner, with the hits and kills hunter ability tests repeat. */
final class HunterBench {
  final SignatureBench bench;
  private final String partner;

  HunterBench(Path data, String partner, Class<? extends SimpleSkill<?>> partnerSkill) {
    this.bench = new SignatureBench(data, List.of(SkillHunter.class, partnerSkill));
    this.partner = partner;
    bench.player.setFoodLevel(20);
  }

  void close() {
    bench.close();
  }

  /** Mutates Hunter leading the partner and learns {@code slot} at {@code level}. */
  void learn(AbilitySlot slot, int level) {
    bench.ability("hunter", partner, slot, level);
  }

  /** Sets {@code slot} to {@code level} on an already mutated pair. */
  void relearn(AbilitySlot slot, int level) {
    bench.kit.learn("hunter", partner, slot, level);
  }

  /** Runs the ability's tick once, then lets the work it scheduled run. */
  void tick(AbilitySlot slot) {
    bench.kit.adaptation("hunter", partner, slot).getSignature().onTick();
    bench.advance(2);
  }

  /** Mutates the pair without learning any of its abilities. */
  void mutateOnly() {
    bench.kit.mutate("hunter", partner);
  }

  /** Sets the original or upgrade {@code id} of {@code skill} to {@code level}, as if learned. */
  <A extends Adaptation<?>> A parent(String skill, Id id, Class<A> type, int level) {
    A adaptation = type.cast(bench.registry.getAdaptation(id));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  HunterMob mob(String type, double x, double z, EntityTrait... traits) {
    HunterMob mob = bench.world.add(new HunterMob(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)));
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  /** A tamed wolf of the bench player. */
  HunterMob pet(double x, double z) {
    HunterMob wolf = mob("wolf", x, z, EntityTrait.ANIMAL, EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  HunterMob zombie(double x, double z) {
    return mob("zombie", x, z, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.UNDEAD, EntityTrait.ZOMBIE);
  }

  /** The bench player takes a melee hit from {@code attacker}. */
  EntityDamageByEntityEvent struckBy(FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** The bench player takes plain damage of {@code cause}. */
  EntityDamageEvent struck(DamageCause cause, String type, double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, cause, Id.minecraft(type), damage, FinalDamage.IDENTITY));
  }

  EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return bench.kit.hit(bench.player, target, damage, false);
  }

  /** An arrow the bench player shot from eye height with {@code velocity}, tracked by the host. */
  FakeProjectile arrow(Vec3 velocity) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 0.5D)));
    arrow.setShooter(bench.player);
    arrow.setVelocity(velocity);
    bench.platform.host().track(arrow);
    return arrow;
  }

  /** {@code arrow} strikes {@code target} for {@code damage}. */
  EntityDamageByEntityEvent shoot(FakeProjectile arrow, FakeLiving target, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
  }

  /** The bench player kills {@code victim} in melee; the posted death with its drops. */
  EntityDeathEvent kill(FakeLiving victim, ItemRef... drops) {
    victim.setHealth(0D);
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(drops), 0));
  }

  /** Tells every snare listener that the bench player's snare caught {@code mob}. */
  void snared(LivingRef mob) {
    for (BiConsumer<PlayerRef, LivingRef> listener : HunterSnares.CATCH_LISTENERS) {
      listener.accept(bench.player, mob);
    }
  }

  /** Every cue and attachment of {@code cue} sent from now on, as it is sent. */
  List<AdaptEffectEvent> cues(Id cue) {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }

  int count(String type) {
    return bench.count(Id.minecraft(type));
  }

  /** Puts {@code AdaptApi.clock()} under the test, starting at the current wall time. */
  Clock clock() {
    Clock clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    return clock;
  }

  /** A wall clock that only moves when told to. */
  static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
