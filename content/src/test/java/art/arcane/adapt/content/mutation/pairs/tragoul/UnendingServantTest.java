package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TragOul leading Chronos, second ability: Unending Servant asks the pack to raise a fallen servant again where it
 * stood. The fake world cannot spawn a real skeleton, so the tests see the pack's spawn request.
 */
class UnendingServantTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillChronos.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aFallenServantRisesWhereItStoodBeforeTheKillingBlow() {
    bench.ability("tragoul", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "chronos", AbilitySlot.SECOND, UnendingServant.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.servantAt(4.5D, 0.5D);
    bench.adapt.post(new EntityDamageEvent(servant, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));
    servant.moveTo(new Loc(bench.world, 7.5D, SignatureBench.Y, 0.5D));

    die(servant);
    assertThat(risen()).isNull();
    bench.advance(61);

    EntityRef again = risen();
    assertThat(again).isNotNull();
    assertThat(again.location().blockX()).isEqualTo(4);
  }

  @Test
  void aReplacementSummonedBeforeTheRiseKeepsTheFallenDown() {
    bench.ability("tragoul", "chronos", AbilitySlot.SECOND, 1);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(4.5D, 0.5D);

    die(servant);
    servants.servantAt(2.5D, 0.5D);
    bench.advance(61);

    assertThat(risen()).isNull();
  }

  @Test
  void withoutTheAbilityAFallenServantStaysDown() {
    bench.kit.mutate("tragoul", "chronos");
    ServantTestRaise.ServantTestMob servant = servants.servantAt(4.5D, 0.5D);

    die(servant);
    bench.advance(61);

    assertThat(risen()).isNull();
  }

  private void die(ServantTestRaise.ServantTestMob servant) {
    servant.setHealth(0D);
    bench.adapt.post(new EntityDeathEvent(servant, null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
  }

  private EntityRef risen() {
    for (EntityRef entity : bench.world.entities()) {
      if (!(entity instanceof ServantTestRaise.ServantTestMob)
          && bench.player.uuid().equals(TragoulSkeletalServant.getServantOwnerId(entity))) {
        return entity;
      }
    }
    return null;
  }
}
