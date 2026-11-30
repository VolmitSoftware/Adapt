package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Stealth, second ability: Smoke Flight drops a smoke cloud on Blood Frenzy's burst. */
class SmokeFlightTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitSpendsGunpowderAndTheCloudBlindsAHunter() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.player.inventory().addItem(FakeItem.of("gunpowder"));
    HunterMob zombie = hunter.zombie(1.5D, 1.5D);
    zombie.setTarget(hunter.bench.player);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(hunter.count("gunpowder")).isZero();
    assertThat(zombie.target()).isNull();
    assertThat(hunter.bench.adapt.post(new EntityTargetEvent(zombie, hunter.bench.player,
        EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
  }

  @Test
  void withoutGunpowderNoCloudRises() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    HunterMob zombie = hunter.zombie(1.5D, 1.5D);
    zombie.setTarget(hunter.bench.player);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.advance(1);

    assertThat(zombie.target()).isEqualTo(hunter.bench.player);
  }

  @Test
  void aSecondHitInsideTheCooldownSpendsNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.player.inventory().addItem(new FakeItem(Id.minecraft("gunpowder"), 2));

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.count("gunpowder")).isEqualTo(1);
  }
}
