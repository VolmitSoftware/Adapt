package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SkullFlaskTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    nether.close();
  }
  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aSkullWithAPotionInTheOffHandBurstsIntoItsCloud() {
    nether.learn(AbilitySlot.SECOND, 1, SkullFlask.class);
    FakeLiving zombie = loaded();

    FakeProjectile skull = nether.skull(new Loc(nether.bench.world, 6D, SignatureBench.Y, 0.5D), Vec3.ZERO);
    nether.launch(skull);
    nether.hitEntity(skull, zombie);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(200);
    assertThat(nether.bench.count(SkullFlask.LINGERING_POTION)).isZero();
  }

  @Test
  void theTopLevelGivesTheWholeDuration() {
    nether.learn(AbilitySlot.SECOND, 3, SkullFlask.class);
    FakeLiving zombie = loaded();

    FakeProjectile skull = nether.skull(new Loc(nether.bench.world, 6D, SignatureBench.Y, 0.5D), Vec3.ZERO);
    nether.launch(skull);
    nether.hitEntity(skull, zombie);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(400);
  }

  @Test
  void anEmptyOffHandThrowsAPlainSkull() {
    nether.learn(AbilitySlot.SECOND, 3, SkullFlask.class);
    nether.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    FakeLiving zombie = nether.zombie(6D, 0.5D);

    FakeProjectile skull = nether.skull(zombie.location(), Vec3.ZERO);
    nether.launch(skull);
    nether.hitEntity(skull, zombie);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  private FakeLiving loaded() {
    nether.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    FakeItem flask = FakeItem.of("lingering_potion");
    flask.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(POISON, 400, 0))));
    nether.bench.player.inventory().setOffHand(flask);
    return nether.zombie(6D, 0.5D);
  }
}
