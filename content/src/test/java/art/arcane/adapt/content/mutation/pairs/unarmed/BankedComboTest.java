package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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

/** Unarmed leading Ranged, third ability: Banked Combo carries combo stacks into a bow shot. */
class BankedComboTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRanged.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private BankedCombo learn(int level) {
    bench.ability("unarmed", "ranged", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "ranged", AbilitySlot.THIRD, BankedCombo.class);
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D)));
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  private double arrowHit(FakeProjectile arrow) {
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  private void switchToBow() {
    bench.player.inventory().setItem(1, FakeItem.of("bow"));
    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1));
  }

  @Test
  void threeBankedStacksAddEighteenPercentAtTheFirstLevel() {
    learn(1);
    moves.combo(zombie, 1, 3);

    switchToBow();

    assertThat(arrowHit(shoot())).isCloseTo(11.8D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsTenPercentAStack() {
    learn(3);
    moves.combo(zombie, 1, 3);

    switchToBow();

    assertThat(arrowHit(shoot())).isCloseTo(13D, within(1.0E-6D));
  }

  @Test
  void aShotWithoutBankedStacksHitsAsUsual() {
    learn(3);

    switchToBow();

    assertThat(arrowHit(shoot())).isEqualTo(10D);
  }

  @Test
  void theBankedArrowTrailsItsStacksAndItsHitMarksWhereItLands() {
    learn(1);
    moves.combo(zombie, 1, 3);
    switchToBow();
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      FakeProjectile arrow = shoot();

      UnarmedCueSpy.Sent trail = spy.named("banked").get(0);
      assertThat(trail.attached()).isTrue();
      assertThat(trail.entity()).isSameAs(arrow);
      assertThat(trail.args().integer("stacks", 0)).isEqualTo(3);

      arrowHit(arrow);

      assertThat(trail.live()).isFalse();
      assertThat(spy.named("banked_hit")).singleElement().satisfies((UnarmedCueSpy.Sent hit) -> {
        assertThat(hit.args().integer("stacks", 0)).isEqualTo(3);
        assertThat(hit.args().has("direction")).isTrue();
      });
    }
  }

  @Test
  void anUnbankedArrowMarksNothing() {
    learn(3);
    switchToBow();
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      arrowHit(shoot());

      assertThat(spy.all()).isEmpty();
    }
  }
}
