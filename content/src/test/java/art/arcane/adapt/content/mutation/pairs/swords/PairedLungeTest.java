package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Golemancy, third ability: Paired Lunge has your golem strike with you. */
class PairedLungeTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;
  private LungeMob golem;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillGolemancy.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    golem = swords.bench.world.add(new LungeMob(Id.minecraft("iron_golem"), new Loc(swords.bench.world, 3.5D, 61D, 2.5D)));
    golem.trait(EntityTrait.GOLEM);
    golem.setAttributeBase(Attributes.ATTACK_DAMAGE, 15D);
    swords.bench.player.setSprinting(true);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aLungeAtTheGolemsTargetHasTheGolemStrikeIt() {
    swords.bench.ability("swords", "golemancy", AbilitySlot.THIRD, 1);
    assertThat(swords.bench.handler("swords", "golemancy", AbilitySlot.THIRD, PairedLunge.class)).isNotNull();
    golem.setTarget(zombie);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(zombie.damageTaken()).isEqualTo(15D);
  }

  @Test
  void aGolemTooFarAwayAtTheFirstLevelStaysOut() {
    swords.bench.ability("swords", "golemancy", AbilitySlot.THIRD, 1);
    golem.moveTo(new Loc(swords.bench.world, 10.5D, 61D, 2.5D));
    golem.setTarget(zombie);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesAGolemSixBlocksOff() {
    swords.bench.ability("swords", "golemancy", AbilitySlot.THIRD, 3);
    golem.moveTo(new Loc(swords.bench.world, 6.5D, 61D, 2.5D));
    golem.setTarget(zombie);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(zombie.damageTaken()).isEqualTo(15D);
  }

  @Test
  void aGolemFightingSomethingElseDoesNotJoin() {
    swords.bench.ability("swords", "golemancy", AbilitySlot.THIRD, 3);

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(zombie.damageTaken()).isZero();
  }
}
