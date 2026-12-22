package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillUnarmed;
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
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Unarmed leading Taming, second ability: Tossed to the Pack sets your pets on a thrown mob. */
class TossedToThePackTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTaming.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private TossedToThePack learn(int level) {
    bench.ability("unarmed", "taming", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "taming", AbilitySlot.SECOND, TossedToThePack.class);
  }

  private FakeLiving wolf() {
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  private double bite(FakeLiving wolf) {
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void aThrownMobTakesHalfAgainAsMuchFromTheFirstBiteAtTheFirstLevel() {
    learn(1);
    FakeLiving wolf = wolf();

    moves.hurl(zombie);

    assertThat(bite(wolf)).isCloseTo(15D, within(1.0E-6D));
    assertThat(bite(wolf)).isEqualTo(10D);
  }

  @Test
  void theTopLevelFirstBiteHitsTwiceAsHard() {
    learn(3);
    FakeLiving wolf = wolf();

    moves.hurl(zombie);

    assertThat(bite(wolf)).isCloseTo(20D, within(1.0E-6D));
  }

  @Test
  void aBiteWithoutAThrowIsPlain() {
    learn(3);
    FakeLiving wolf = wolf();

    assertThat(bite(wolf)).isEqualTo(10D);
  }

  @Test
  void eachPetLungesWithItsOwnVoiceAndOnlyTheBonusBiteNicksTheTarget() {
    learn(1);
    FakeLiving wolf = wolf();
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); MockedStatic<UnarmedFx> fx = mockStatic(UnarmedFx.class, CALLS_REAL_METHODS)) {
      moves.hurl(zombie);

      assertThat(spy.named("pack_lunge")).singleElement()
          .satisfies((UnarmedCueSpy.Sent lunge) -> assertThat(lunge.args().id("species", null)).isEqualTo(Id.minecraft("wolf")));
      fx.verify(() -> UnarmedFx.line(any(), any(), any(), any(), any(), any(), anyInt()), never());

      bite(wolf);
      bite(wolf);

      assertThat(spy.named("pack_bite")).singleElement()
          .satisfies((UnarmedCueSpy.Sent nick) -> assertThat(nick.args().color("tint", null)).isEqualTo(TossedToThePack.ZOMBIE_SKIN));
    }
  }

  @Test
  void aSkeletonIsBittenToTheBone() {
    assertThat(TossedToThePack.skin(Id.minecraft("skeleton"))).isEqualTo(TossedToThePack.BONE);
    assertThat(TossedToThePack.skin(Id.minecraft("cow"))).isEqualTo(TossedToThePack.RAW_FLESH);
  }
}
