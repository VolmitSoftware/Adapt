package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.adaptation.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Swords, first ability: Swarm Blade raises bees that guard the patch you fight in. */
class SwarmBladeTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final Id POISON = Id.minecraft("poison");
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSwords.class));
    bench.world.spawns(BEE, (Loc at) -> new HerbalismMob(BEE, at));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void beesBesideTheTargetStingItWithPoisonedBladePoison() {
    learn(1);
    bench.upgrade("swords", Witherblade.class, 1);
    grassBesideTarget();
    FakeLiving zombie = zombie();

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(1);

    assertThat(bench.player.inventory().offHand().isEmpty()).as("no flower needed").isTrue();
    assertThat(summoned()).hasSize(2);
    assertThat(zombie.health()).isLessThan(20D);
    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aMonsterWalkingIntoThePatchIsStungAndPoisoned() {
    learn(1);
    bench.upgrade("swords", Witherblade.class, 1);
    grassBesideTarget();
    FakeLiving zombie = zombie();
    bench.kit.hit(bench.player, zombie, 1D, false);
    zombie.remove();

    FakeLiving skeleton = monster("skeleton", 4.5D, 1.5D);
    bench.advance(11);

    assertThat(skeleton.health()).isLessThan(20D);
    assertThat(skeleton.hasEffect(POISON)).isTrue();
  }

  @Test
  void aMobThatRunsOffThePatchIsNotChased() {
    learn(1);
    grassBesideTarget();
    FakeLiving zombie = zombie();
    bench.kit.hit(bench.player, zombie, 1D, false);
    double stung = zombie.health();

    zombie.teleport(new Loc(bench.world, 13.5D, Y, 0.5D), null);
    bench.advance(30);

    assertThat(zombie.health()).isEqualTo(stung);
    assertThat(summoned()).allSatisfy((EntityRef bee) -> assertThat(bee.velocity().x()).isLessThanOrEqualTo(0D));
  }

  @Test
  void aStingAfterTheCooldownStartsNoNewSwarm() {
    learn(1);
    PairCooldowns.set(bench.handler("herbalism", "swords", AbilitySlot.FIRST, SwarmBlade.class), 0L);
    grassBesideTarget();
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 3.5D, Y, 0.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        super.damage(amount, source);
        bench.adapt.post(new EntityDamageByEntityEvent(this, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
            Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY));
      }
    });
    zombie.trait(EntityTrait.MONSTER);
    zombie.setHealth(20D);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(31);

    assertThat(zombie.health()).isLessThan(19D);
    assertThat(summoned()).hasSize(2);
  }

  @Test
  void aStingDoesNotCountAsAMeleeHit() {
    learn(1);
    grassBesideTarget();
    List<Boolean> dealing = new ArrayList<>();
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 3.5D, Y, 0.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        dealing.add(AbilityDamage.dealing());
        super.damage(amount, source);
      }
    });
    zombie.trait(EntityTrait.MONSTER);
    zombie.setHealth(20D);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(1);

    assertThat(dealing).isNotEmpty().containsOnly(true);
  }

  @Test
  void aCowInThePatchIsNotStung() {
    learn(3);
    grassBesideTarget();
    FakeLiving zombie = zombie();
    bench.kit.hit(bench.player, zombie, 1D, false);
    zombie.remove();

    HerbalismMob cow = HerbalismMob.animal(bench.platform, Id.minecraft("cow"), 4.5D, 1.5D);
    bench.advance(21);

    assertThat(cow.health()).isEqualTo(20D);
  }

  @Test
  void farBeesAreCalledToTheTarget() {
    learn(3);
    grassBesideTarget();
    FakeLiving zombie = zombie();
    HerbalismMob bee = HerbalismMob.animal(bench.platform, BEE, -5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(bee.velocity().x()).as("pushed toward the target at x 3.5").isPositive();
    assertThat(summoned()).as("wild bees count toward the four").hasSize(3);
  }

  @Test
  void aTargetOnBareStoneCallsNoBees() {
    learn(3);
    for (int x = -1; x <= 8; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    FakeLiving zombie = zombie();
    HerbalismMob bee = HerbalismMob.animal(bench.platform, BEE, -5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(20);

    assertThat(bee.velocity().lengthSquared()).isZero();
    assertThat(summoned()).isEmpty();
  }

  @Test
  void aShieldInTheOffHandStillCallsTheSwarm() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    grassBesideTarget();
    FakeLiving zombie = zombie();

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(summoned()).hasSize(2);
  }

  @Test
  void withoutASwordNoBeesCome() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    grassBesideTarget();
    FakeLiving zombie = zombie();

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void aCancelledHitCallsNoBees() {
    learn(3);
    grassBesideTarget();
    FakeLiving zombie = zombie();

    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(zombie, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
    hit.setCancelled(true);
    bench.adapt.post(hit);

    assertThat(summoned()).isEmpty();
  }

  @Test
  void aSwarmSendsSwarmPatchWithTheSwarmReach() {
    learn(1);
    grassBesideTarget();
    FakeLiving zombie = zombie();

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.kit.hit(bench.player, zombie, 1D, false);

      assertThat(spy.named("swarm_patch")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().number("radius", 0D)).isEqualTo(4D);
        assertThat(sent.at().y()).isEqualTo((double) SignatureBench.Y);
      });
      assertThat(spy.named("bees_rise")).hasSize(2);
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "swords", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "swords", AbilitySlot.FIRST, SwarmBlade.class).getRequired()).isEmpty();
  }

  private void grassBesideTarget() {
    bench.world.set(3, SignatureBench.Y - 1, 1, "grass_block");
  }

  private FakeLiving zombie() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, Y, 0.5D);
    zombie.setHealth(20D);
    return zombie;
  }

  private FakeLiving monster(String type, double x, double z) {
    FakeLiving mob = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, Y, z)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setHealth(20D);
    return mob;
  }

  private List<EntityRef> summoned() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.isValid() && SummonedBees.isSummoned(entity))
        .toList();
  }
}
