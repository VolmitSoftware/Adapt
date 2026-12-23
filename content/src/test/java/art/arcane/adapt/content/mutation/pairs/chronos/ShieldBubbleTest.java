package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.CueClients;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Blocking, third ability: Shield Bubble carries frozen shots along with you. */
class ShieldBubbleTest {
  /** Borrowed Time holds 16 percent of the first hit on the bench player; each test hits a victim once. */
  private static final double FIRST_HIT = 0.84D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Vec3 FLIGHT = new Vec3(-1D, 0D, 0D);

  @Test
  void aShotAtTheShieldIsHeldAndWalkedForward() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    Loc start = ShieldBubble.shieldCenter(bench.player);
    FakeProjectile arrow = arrowAt(start);

    bench.advance(2);
    Vec3 held = arrow.velocity();
    bench.player.teleport(bench.player.location().add(2D, 0D, 0D), TeleportCause.PLUGIN);
    bench.advance(2);

    assertThat(held).isEqualTo(Vec3.ZERO);
    assertThat(arrow.hasGravity()).isFalse();
    assertThat(arrow.location().x() - start.x()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void shotsFromAnySideFreeze() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    Loc center = ShieldBubble.shieldCenter(bench.player);
    List<FakeProjectile> arrows = new ArrayList<>();
    for (Vec3 offset : List.of(new Vec3(2D, 0D, 0D), new Vec3(-2D, 0D, 0D), new Vec3(0D, 0D, 2D), new Vec3(0D, 0D, -2D),
        new Vec3(0D, 2D, 0D))) {
      arrows.add(arrowAt(center.add(offset.x(), offset.y(), offset.z())));
    }

    bench.advance(2);

    assertThat(arrows).allSatisfy((FakeProjectile arrow) -> {
      assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
      assertThat(arrow.hasGravity()).isFalse();
    });
  }

  @Test
  void withoutMirrorGuardShotsDropWhenItEnds() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));

    bench.advance(124);

    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(arrow.hasGravity()).isTrue();
    assertThat(arrow.shooter()).isNotSameAs(bench.player);
  }

  @Test
  void theBubbleLastsSixSecondsAtTheFirstLevelAndTenAtTheTop() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));

    bench.advance(110);
    assertThat(arrow.hasGravity()).isFalse();
    bench.advance(14);
    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void withMirrorGuardShotsReturn() {
    learn(1);
    bench.upgrade("blocking", MirrorGuard.class, 1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeLiving skeleton = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -12.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));
    arrow.setShooter(skeleton);

    bench.advance(124);

    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(arrow.velocity().z()).isLessThan(-0.5D);
    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void alliesInsideTakeLess() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    FakePlayer mate = bench.platform.player("Mate", 1.5D, SignatureBench.Y, 1.5D);
    bench.player.addTeammate(mate);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 3.5D);
    bench.advance(2);

    EntityDamageByEntityEvent ownerHit = bite(bench.player, zombie, 10D);
    EntityDamageByEntityEvent mateHit = bite(mate, zombie, 10D);

    assertThat(ownerHit.damage()).isCloseTo(10D * FIRST_HIT * 0.7D, within(1.0E-9D));
    assertThat(mateHit.damage()).isCloseTo(10D * 0.7D, within(1.0E-9D));
  }

  @Test
  void theTopLevelCutsHalf() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 3.5D);
    bench.advance(2);

    assertThat(bite(bench.player, zombie, 10D).damage()).isCloseTo(10D * FIRST_HIT * 0.5D, within(1.0E-9D));
  }

  @Test
  void aStrangerOutsideOrWithoutTheTeamTakesFullDamage() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    FakePlayer stranger = bench.platform.player("Stranger", 1.5D, SignatureBench.Y, 1.5D);
    FakePlayer far = bench.platform.player("Far", 20.5D, SignatureBench.Y, 0.5D);
    bench.player.addTeammate(far);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 3.5D);
    bench.advance(2);

    assertThat(bite(stranger, zombie, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(bite(far, zombie, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void playerHitsAreNotSoftened() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 3.5D);
    bench.advance(2);

    assertThat(bite(bench.player, rival, 10D).damage()).isCloseTo(10D * FIRST_HIT, within(1.0E-9D));
  }

  @Test
  void reductionCapsAtSixtyPercentWithLivingWall() {
    learn(3);
    bench.upgrade("blocking", LivingWall.class, 3);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 3.5D);
    bench.advance(2);

    assertThat(bite(bench.player, zombie, 10D).damage()).isCloseTo(10D * FIRST_HIT * 0.4D, within(1.0E-6D));
  }

  private EntityDamageByEntityEvent bite(FakePlayer victim, FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void withoutAShieldNothingFollows() {
    learn(3);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));

    bench.advance(2);

    assertThat(arrow.velocity()).isEqualTo(FLIGHT);
  }

  @Test
  void withoutAFieldAClientWithTheModSeesTheMarksOfTheBubbleToo() {
    Id marks = Id.minecraft("gold_block");
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    CueClients clients = CueClients.install(bench.adapt, bench.player);
    FakePlayer plain = clients.plain(2.5D, SignatureBench.Y, 2.5D);

    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    bench.advance(60);

    assertThat(clients.shown(bench.player)).contains(marks);
    assertThat(clients.shown(plain)).contains(marks);
  }

  private void learn(int level) {
    bench.ability("chronos", "blocking", AbilitySlot.THIRD, level);
    bench.handler("chronos", "blocking", AbilitySlot.THIRD, ShieldBubble.class);
  }

  private FakeProjectile arrowAt(Loc at) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), at);
    arrow.setVelocity(FLIGHT);
    return bench.world.add(arrow);
  }
}
