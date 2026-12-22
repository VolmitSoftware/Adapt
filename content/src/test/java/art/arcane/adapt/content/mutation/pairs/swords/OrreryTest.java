package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Architect, first ability: Orrery spins carried blocks round you after a crimson slash. */
class OrreryTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final double CHEST = SignatureBench.Y + 1.2D;

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;
  private FakeLiving target;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillArchitect.class));
    swords.bench.platform.items().hardness("cobblestone", 2F, 6F);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, SignatureBench.Y, 14D);
    zombie.setHealth(200D);
    target = MutationKit.zombie(swords.bench.world, 3.0D, SignatureBench.Y, 0.5D);
    target.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSlashWithBlocksStartsTheRingAndLiftsFourAtTheFirstLevel() {
    learn(1);
    assertThat(swords.bench.handler("swords", "architect", AbilitySlot.FIRST, Orrery.class)).isNotNull();
    carry(16);

    slash();

    assertThat(carried()).isEqualTo(12);
  }

  @Test
  void theTopLevelLiftsEightBlocks() {
    learn(3);
    carry(16);

    slash();

    assertThat(carried()).isEqualTo(8);
  }

  @Test
  void fewerThanFourBlocksDoNothing() {
    learn(3);
    carry(3);

    slash();

    assertThat(carried()).isEqualTo(3);
    assertThat(swords.bench.ready(orrery())).isTrue();
  }

  @Test
  void theRingHitsACreatureAtMostOnceASecondForHeftDamagePlusTheBonus() {
    learn(1);
    carry(16);
    slash();
    double before = target.health();

    swords.bench.advance(19);
    double once = target.health();
    swords.bench.advance(20);

    double hit = orrery().heftDamage(COBBLE) + 2D;
    assertThat(before - once).isCloseTo(hit, within(1.0E-6D));
    assertThat(once - target.health()).isCloseTo(hit, within(1.0E-6D));
  }

  @Test
  void theRingKnocksACreatureOutward() {
    learn(1);
    carry(16);
    slash();
    target.setVelocity(Vec3.ZERO);

    swords.bench.advance(19);

    assertThat(target.velocity().x()).isGreaterThan(0.3D);
  }

  @Test
  void aBossTakesTheDamageButNoKnockback() {
    learn(1);
    carry(16);
    target.remove();
    slash();
    FakeLiving warden = swords.bench.world.add(new FakeLiving(Id.minecraft("warden"),
        new Loc(swords.bench.world, 3.0D, SignatureBench.Y, 0.5D)));
    warden.trait(EntityTrait.ENEMY);
    warden.setHealth(200D);

    swords.bench.advance(19);

    assertThat(warden.health()).isLessThan(200D);
    assertThat(warden.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aPlayerYouMayFightTakesHalfTheDamage() {
    learn(1);
    carry(16);
    target.remove();
    slash();
    FakePlayer rival = swords.bench.platform.player("Rival", 3.0D, SignatureBench.Y, 0.5D);
    swords.bench.adapt.join(rival);
    rival.setHealth(20D);

    swords.bench.advance(19);

    assertThat(20D - rival.health()).isCloseTo((orrery().heftDamage(COBBLE) + 2D) * 0.5D, within(1.0E-6D));
  }

  @Test
  void anArrowCrossingTheRingStopsAndDrops() {
    learn(1);
    carry(16);
    slash();
    FakeProjectile arrow = arrow(new Vec3(0.5D, CHEST, 4.5D), new Vec3(0D, 0D, -1.5D));

    swords.bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, -0.1D, 0D));
  }

  @Test
  void anArrowFiredFromInsideTheRingPassesOut() {
    learn(1);
    carry(16);
    slash();
    FakeProjectile arrow = arrow(new Vec3(0.5D, CHEST, 1.5D), new Vec3(0D, 0D, 1.5D));

    swords.bench.advance(1);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(0D, 0D, 1.5D));
  }

  @Test
  void whenTheRingEndsOneInFourCrumblesAndTheRestComeBack() {
    learn(1);
    carry(16);
    slash();

    swords.bench.advance(110);

    assertThat(carried()).isEqualTo(15);
  }

  @Test
  void loggingOutReturnsTheHeldBlocks() {
    learn(1);
    carry(16);
    slash();

    swords.bench.adapt.post(new PlayerQuitEvent(swords.bench.player));

    assertThat(carried()).isEqualTo(16);
  }

  @Test
  void dyingDropsTheHeldBlocks() {
    learn(1);
    carry(16);
    slash();

    swords.bench.adapt.post(new PlayerDeathEvent(swords.bench.player, null, null, null, DamageCause.ENTITY_ATTACK,
        List.of(), 0, false, false, 0, 0, 0));

    assertThat(carried()).isEqualTo(12);
    assertThat(swords.bench.count(COBBLE)).isEqualTo(16);
  }

  @Test
  void theCooldownShortensWithLevel() {
    learn(1);
    assertThat(orrery().cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(orrery().cooldownMillis(3)).isEqualTo(12_000L);
    carry(16);
    slash();
    swords.bench.advance(110);

    assertThat(swords.bench.ready(orrery())).isFalse();
  }

  @Test
  void aStonePassingTheCreaturesAngleThisTickHitsIt() {
    double step = Math.PI * 2D / 20D;
    assertThat(Orrery.sweptStone(0D, step, step * 0.5D, 0.1D, 4)).isEqualTo(0);
    assertThat(Orrery.sweptStone(0D, step, Math.PI * 0.5D + 0.05D, 0.1D, 4)).isEqualTo(1);
    assertThat(Orrery.sweptStone(0D, step, Math.PI * 0.25D, 0.1D, 4)).isEqualTo(-1);
  }

  @Test
  void onlyShotsComingInFromOutsideCrossTheRing() {
    assertThat(Orrery.crosses(new Vec3(0D, 0D, 4D), new Vec3(0D, 0D, -1.5D), 3D)).isTrue();
    assertThat(Orrery.crosses(new Vec3(0D, 0D, 4D), new Vec3(1.5D, 0D, 0D), 3D)).isFalse();
    assertThat(Orrery.crosses(new Vec3(0D, 0D, 1D), new Vec3(0D, 0D, 1.5D), 3D)).isFalse();
  }

  private FakeProjectile arrow(Vec3 at, Vec3 velocity) {
    FakeLiving skeleton = MutationKit.zombie(swords.bench.world, 0.5D, SignatureBench.Y, 9D);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(swords.bench.world, at.x(), at.y(), at.z()));
    arrow.setShooter(skeleton);
    arrow.setVelocity(velocity);
    return swords.bench.world.add(arrow);
  }

  private void learn(int level) {
    swords.bench.ability("swords", "architect", AbilitySlot.FIRST, level);
  }

  private Orrery orrery() {
    return swords.bench.handler("swords", "architect", AbilitySlot.FIRST, Orrery.class);
  }

  private void carry(int amount) {
    swords.bench.player.inventory().addItem(new FakeItem(COBBLE, amount));
  }

  private int carried() {
    return swords.bench.player.inventory().contents().stream()
        .filter((ItemRef item) -> COBBLE.equals(item.type())).mapToInt(ItemRef::amount).sum();
  }

  private void slash() {
    swords.fillFlow(zombie);
    swords.crit(zombie);
  }
}
