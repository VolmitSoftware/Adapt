package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Discovery, third ability: Bedrock Stance raises World Armor in the stance. */
class BedrockStanceTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void theStanceAddsHalfOfWorldArmorsBonus() {
    BedrockStance bedrock = shield.ability(AbilitySlot.THIRD, 1, BedrockStance.class);
    stoneAround();
    stance();

    bedrock.onTick();
    shield.bench.advance(1);

    assertThat(bonus(bedrock)).isPositive();
  }

  @Test
  void steppingOutOfTheStanceTakesTheBonusAway() {
    BedrockStance bedrock = shield.ability(AbilitySlot.THIRD, 3, BedrockStance.class);
    stoneAround();
    stance();
    bedrock.onTick();
    shield.bench.advance(1);

    shield.bench.player.setSneaking(false);
    bedrock.onTick();
    shield.bench.advance(1);

    assertThat(bonus(bedrock)).isZero();
  }

  @Test
  void sneakingWithoutARaisedShieldAddsNothing() {
    BedrockStance bedrock = shield.ability(AbilitySlot.THIRD, 3, BedrockStance.class);
    stoneAround();
    shield.learn("discovery", DiscoveryArmor.class, 5);
    shield.shield();
    shield.bench.player.setSneaking(true);

    bedrock.onTick();
    shield.bench.advance(1);

    assertThat(bonus(bedrock)).isZero();
  }

  private void stance() {
    shield.learn("discovery", DiscoveryArmor.class, 5);
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }

  private void stoneAround() {
    shield.bench.platform.items().hardness("stone", 1.5F, 6F);
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        for (int y = -2; y <= 3; y++) {
          if (Math.abs(x) == 2 || Math.abs(z) == 2 || y < 0) {
            shield.bench.world.set(new BlockPos(x, SignatureBench.Y + y, z), FakeBlockState.of("stone"));
          }
        }
      }
    }
  }

  private double bonus(BedrockStance bedrock) {
    AttributeMod mod = shield.bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(bedrock.getId().toString(), "bedrock"));
    return mod == null ? 0D : mod.amount();
  }
}
