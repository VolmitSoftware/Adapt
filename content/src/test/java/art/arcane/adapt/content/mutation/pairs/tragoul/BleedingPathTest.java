package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.adaptation.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Agility, second ability: Bleeding Path leaves a blood trail that hurts hostile mobs. */
class BleedingPathTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAgility.class));
    zombie = OverflowHealBench.hunter(bench, 0.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobOnTheTrailBleedsHalfAHealthAtTheFirstLevel() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);

    path.step(bench.player, System.currentTimeMillis());
    bench.advance(1);

    assertThat(zombie.health()).isEqualTo(19.5D);
  }

  @Test
  void theTopLevelBleedsMore() {
    BleedingPath path = learn(3);
    bench.player.setSprinting(true);

    path.step(bench.player, System.currentTimeMillis());
    bench.advance(1);

    assertThat(zombie.health()).isEqualTo(18.5D);
  }

  @Test
  void walkingLeavesNoTrail() {
    BleedingPath path = learn(3);

    path.step(bench.player, System.currentTimeMillis());
    bench.advance(1);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aSlowSprintLeavesNoTrail() {
    bench.ability("tragoul", "agility", AbilitySlot.SECOND, 3);
    BleedingPath path = bench.handler("tragoul", "agility", AbilitySlot.SECOND, BleedingPath.class);
    bench.player.setSprinting(true);

    path.step(bench.player, System.currentTimeMillis());
    bench.advance(1);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void theBleedIsAbilityDamageSoMeleeUpgradesSkipIt() {
    BleedingPath path = learn(1);
    bench.player.setSprinting(true);
    List<Boolean> dealing = new ArrayList<>();
    FakeLiving mob = bench.platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.platform.world(), 0.5D, 61D, 0.5D)) {
      @Override
      public void damage(double amount, EntityRef source) {
        dealing.add(AbilityDamage.dealing());
        super.damage(amount, source);
      }
    });
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);

    path.step(bench.player, System.currentTimeMillis());
    bench.advance(1);

    assertThat(dealing).isNotEmpty().containsOnly(true);
  }

  private BleedingPath learn(int level) {
    bench.ability("tragoul", "agility", AbilitySlot.SECOND, level);
    BleedingPath path = bench.handler("tragoul", "agility", AbilitySlot.SECOND, BleedingPath.class);
    path.getConfig().minimumRunBonus = 0D;
    return path;
  }
}
