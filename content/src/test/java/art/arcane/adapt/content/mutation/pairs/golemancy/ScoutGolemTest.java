package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ScoutGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillDiscovery.class;
  }

  @Override
  String partner() {
    return "discovery";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aFollowingGolemFindsAChestNearIt() {
    learn(1);
    ScoutGolem scout = handler(ScoutGolem.class);
    rig.golem(GolemBody.IRON, GolemCoreType.BLANK, 6.5D, 0.5D).mode(GolemMode.FOLLOW);
    BlockPos chest = new BlockPos(9, SignatureBench.Y, 0);
    bench.world.set(chest.x(), chest.y(), chest.z(), "chest");
    bench.world.blockEntity(chest);

    scout.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aGolemPastAWallFindsAChestYouCannotSee() {
    learn(1);
    ScoutGolem scout = handler(ScoutGolem.class);
    rig.golem(GolemBody.IRON, GolemCoreType.BLANK, 6.5D, 0.5D).mode(GolemMode.FOLLOW);
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 3; y++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(4, y, z, "stone");
      }
    }
    BlockPos chest = new BlockPos(12, SignatureBench.Y, 0);
    bench.world.set(chest.x(), chest.y(), chest.z(), "chest");
    bench.world.blockEntity(chest);

    scout.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void withNothingAroundItFindsNothing() {
    learn(1);
    ScoutGolem scout = handler(ScoutGolem.class);
    rig.golem(GolemBody.IRON, GolemCoreType.BLANK, 6.5D, 0.5D).mode(GolemMode.FOLLOW);

    scout.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
