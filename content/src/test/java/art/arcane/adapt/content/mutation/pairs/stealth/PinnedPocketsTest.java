package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Kinetics, second ability: Pinned Pockets robs mobs held by your Impale Pin. */
class PinnedPocketsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPinnedMobIsRobbedThoughItSeesYou() {
    bench.ability("stealth", "kinetics", AbilitySlot.SECOND, 3);
    bench.handler("stealth", "kinetics", AbilitySlot.SECOND, PinnedPockets.class).getConfig().cutpurseChance = 1D;
    StealthPairMob mob = loaded();
    mob.addEffect(EffectInstance.of(Id.minecraft("slowness"), 60, 2).withAmbient(true));

    bench.kit.hit(bench.player, mob, 1D, false);
    bench.advance(1);

    assertThat(bench.player.inventory().contains(Id.minecraft("emerald"), 1)).isTrue();
  }

  @Test
  void aFreeMobKeepsItsPockets() {
    bench.ability("stealth", "kinetics", AbilitySlot.SECOND, 3);
    bench.handler("stealth", "kinetics", AbilitySlot.SECOND, PinnedPockets.class).getConfig().cutpurseChance = 1D;

    bench.kit.hit(bench.player, loaded(), 1D, false);
    bench.advance(1);

    assertThat(bench.player.inventory().contains(Id.minecraft("emerald"), 1)).isFalse();
  }

  private StealthPairMob loaded() {
    StealthPairMob mob = PairTests.mob(bench);
    bench.platform.host().animals().setLoot(mob, List.of(bench.platform.host().items().create(Id.minecraft("emerald"))));
    return mob;
  }
}
