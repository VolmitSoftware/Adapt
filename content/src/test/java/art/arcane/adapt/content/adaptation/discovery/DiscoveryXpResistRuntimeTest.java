package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoveryXpResistRuntimeTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlayerShortOfLevelsIsToldHowManyTheSaveNeeds() {
    DiscoveryXpResist.Config config = learn().getConfig();
    config.levelCostAdd = 5;
    config.amplifier = 1D;
    config.levelDrain = 0;
    player.setLevel(2);
    player.setHealth(6D);

    EntityDamageEvent hit = adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 4D,
        FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(4D);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains(Text.key("adapt.discovery.resist.needs").withMarkup("levels", "5").resolve()));
  }

  private DiscoveryXpResist learn() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof DiscoveryXpResist resist) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 1);
        return resist;
      }
    }
    throw new AssertionError("No Experimental Resistance");
  }
}
