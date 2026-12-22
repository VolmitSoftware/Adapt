package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Nether, third ability: Lava Fishing pulls Nether loot out of lava. */
class LavaFishingTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aQuickRecastCannotFarmTheLoot() {
    sea.ability(AbilitySlot.THIRD, 3, LavaFishing.class);
    sea.bench.world.environment(Environment.NETHER, 1L);
    sea.bench.world.set(3, SignatureBench.Y, 0, "lava");
    int before = sea.bench.world.items().size();
    sea.bench.adapt.post(new PlayerFishEvent(sea.bench.player, null, sea.bobber(3.5D, SignatureBench.Y, 0.5D, 15),
        PlayerFishEvent.State.REEL_IN, 0));
    assertThat(sea.bench.world.items()).hasSize(before);
  }

  @Test
  void aTopRankCastInTheNetherNeedsNoPotionOrForcedOdds() {
    sea.ability(AbilitySlot.THIRD, 3, LavaFishing.class);
    sea.bench.world.environment(Environment.NETHER, 1L);
    int before = sea.bench.world.items().size();
    reel();
    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aBobberLeftInLavaCatchesNetherLoot() {
    LavaFishing ability = sea.ability(AbilitySlot.THIRD, 1, LavaFishing.class);
    ability.getConfig().baseChance = 1D;
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 600, 0));
    int before = sea.bench.world.items().size();

    reel();

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aSecondCatchWaitsOutTheCooldown() {
    LavaFishing ability = sea.ability(AbilitySlot.THIRD, 3, LavaFishing.class);
    ability.getConfig().baseChance = 1D;
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 600, 0));
    int before = sea.bench.world.items().size();

    reel();
    reel();

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void outsideTheNetherWithoutFireResistanceNothingBites() {
    LavaFishing ability = sea.ability(AbilitySlot.THIRD, 3, LavaFishing.class);
    ability.getConfig().baseChance = 1D;
    int before = sea.bench.world.items().size();

    reel();

    assertThat(sea.bench.world.items()).hasSize(before);
  }

  private void reel() {
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y, 0), FakeBlockState.of("lava"));
    sea.bench.adapt.post(new PlayerFishEvent(sea.bench.player, null, sea.bobber(3.5D, SignatureBench.Y, 0.5D, 200),
        PlayerFishEvent.State.REEL_IN, 0));
  }
}
