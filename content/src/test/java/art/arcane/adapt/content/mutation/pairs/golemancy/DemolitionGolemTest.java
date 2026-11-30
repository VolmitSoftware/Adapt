package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class DemolitionGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillArchitect.class;
  }

  @Override
  String partner() {
    return "architect";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void sneakClickingYourBreakerTakesDownOnlyYourPlacedBlocks() {
    learn(1);
    DemolitionGolem demolition = handler(DemolitionGolem.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    bench.world.set(4, SignatureBench.Y, 2, "oak_planks");
    bench.world.set(2, SignatureBench.Y, 2, "stone");
    bench.player.setSneaking(true);

    try (MockedStatic<XpProvenance> provenance = placedAt(4, 2)) {
      bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(3.5D, 62D, 0.5D)));
      demolition.onTick();
      bench.advance(2);
    }

    assertThat(bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 2)).isAir()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 2)).isAir()).isFalse();
  }

  @Test
  void aPlainClickStartsNothing() {
    learn(3);
    DemolitionGolem demolition = handler(DemolitionGolem.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    bench.world.set(4, SignatureBench.Y, 2, "oak_planks");

    try (MockedStatic<XpProvenance> provenance = placedAt(4, 2)) {
      bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(3.5D, 62D, 0.5D)));
      demolition.onTick();
      bench.advance(2);
    }

    assertThat(bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 2)).isAir()).isFalse();
  }

  /** Placement records that know only the block at ({@code x}, Y, {@code z}) as placed by a player. */
  private static MockedStatic<XpProvenance> placedAt(int x, int z) {
    MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer(invocation -> {
      BlockRef block = invocation.getArgument(0);
      return block.x() == x && block.y() == SignatureBench.Y && block.z() == z;
    });
    return provenance;
  }
}
