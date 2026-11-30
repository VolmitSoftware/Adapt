package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Swords: Running Wound, Anvil to Blade and Pinned Stride. */
class SwordsPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void runningWoundBleedsTheTargetAfterAFastHit() {
    k.learn(AbilitySlot.FIRST, 1, RunningWound.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("swords", Witherblade.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(70);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(3D);
  }

  @Test
  void anvilToBladeLendsTheNextSwordHitTheExecutionerBonus() {
    k.learn(AbilitySlot.SECOND, 1, AnvilToBlade.class);
    k.bench.upgrade("swords", DuelistsVerdict.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    k.smash(zombie, 4F);
    k.bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage()).isGreaterThanOrEqualTo(13D - 1.0E-9D);
  }

  @Test
  void pinnedStrideHobblesAPinnedMob() {
    PinnedStride ability = k.learn(AbilitySlot.THIRD, 1, PinnedStride.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 4.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "pinned-stride")).amount())
        .isCloseTo(-0.3D, within(1.0E-9D));
  }
}
