package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgilityMasterworkLevelTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private AgilitySuperJump superJump;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (adaptation instanceof AgilitySuperJump jump) {
        superJump = jump;
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, adaptation.getMaxLevel());
      }
    }
    bench.advance(1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMasterworkedSuperJumpChargesHigherThanItsMaxLevel() {
    double atMax = chargedJump();
    release();

    PlayerProfile owner = AdaptApi.players().require(bench.player);
    owner.skill(SkillAgility.ID).setLevel(100);
    owner.masterwork(SkillAgility.ID);
    assertThat(superJump.masterworked(bench.player)).isTrue();

    assertThat(chargedJump()).isGreaterThan(atMax);
  }

  @Test
  void superJumpHeightKeepsRisingPastTheMaxLevel() {
    int max = superJump.getMaxLevel();

    assertThat(superJump.getJumpHeight(max + 1)).isGreaterThan(superJump.getJumpHeight(max));
    assertThat(superJump.getJumpHeight(max + 10)).isGreaterThan(superJump.getJumpHeight(max + 1));
  }

  private double chargedJump() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);
    return bench.player.attributeValue(Attributes.JUMP_STRENGTH);
  }

  private void release() {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.advance(1);
  }
}
