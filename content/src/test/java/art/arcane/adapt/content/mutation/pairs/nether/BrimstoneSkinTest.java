package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BrimstoneSkinTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    nether.close();
  }
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @Test
  void breakingNetherStoneHardensYou() {
    nether.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    BrimstoneSkin ability = nether.learn(AbilitySlot.THIRD, 1, BrimstoneSkin.class);
    ability.getConfig().blocksPerStackByLevel = new int[]{1, 1, 1};

    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(nether.bench.player.effect(RESISTANCE).amplifier()).isZero();
  }

  @Test
  void theTopLevelNeedsTwoBreaksPerStack() {
    nether.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    nether.learn(AbilitySlot.THIRD, 3, BrimstoneSkin.class);

    nether.bench.breakBlock(nether.stone("netherrack"));
    assertThat(nether.bench.player.hasEffect(RESISTANCE)).isFalse();
    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(nether.bench.player.hasEffect(RESISTANCE)).isTrue();
  }

  @Test
  void otherStoneDoesNotHarden() {
    nether.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    BrimstoneSkin ability = nether.learn(AbilitySlot.THIRD, 1, BrimstoneSkin.class);
    ability.getConfig().blocksPerStackByLevel = new int[]{1, 1, 1};

    nether.bench.breakBlock(nether.stone("stone"));

    assertThat(nether.bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void whereNoLayerIsWornAClientWithTheModSeesTheCrustAsAShell() {
    nether.bench.platform.host().effect(RESISTANCE, EffectCategory.BENEFICIAL, false);
    BrimstoneSkin ability = nether.learn(AbilitySlot.THIRD, 1, BrimstoneSkin.class);
    ability.getConfig().blocksPerStackByLevel = new int[]{1, 1, 1};
    CueClients clients = CueClients.install(nether.bench.adapt, nether.bench.player);

    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(clients.cues(nether.bench.player)).containsOnlyOnce(Looks.SHELL);
  }
}
