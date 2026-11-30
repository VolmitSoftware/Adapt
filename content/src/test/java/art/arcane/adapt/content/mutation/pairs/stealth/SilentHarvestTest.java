package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Trag'oul, first ability: Silent Harvest raises a servant from an unseen kill. */
class SilentHarvestTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenKillRaisesASkeleton() {
    bench.ability("stealth", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "tragoul", AbilitySlot.FIRST, SilentHarvest.class)).isNotNull();
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);
    long before = skeletons();

    bench.kit.hit(bench.player, mob, 1D, false);
    die(mob);

    assertThat(skeletons()).isEqualTo(before + 1L);
  }

  @Test
  void aSeenKillRaisesNothing() {
    bench.ability("stealth", "tragoul", AbilitySlot.FIRST, 3);
    StealthPairMob mob = PairTests.mob(bench);
    long before = skeletons();

    bench.kit.hit(bench.player, mob, 1D, false);
    die(mob);

    assertThat(skeletons()).isEqualTo(before);
  }

  private void die(StealthPairMob mob) {
    bench.adapt.post(new EntityDeathEvent(mob, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  private long skeletons() {
    return bench.world.entities().stream().filter(entity -> "skeleton".equals(entity.type().path())).count();
  }
}
