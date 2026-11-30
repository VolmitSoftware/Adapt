package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import java.util.List;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Brewing, first ability: Tinctured Mortar sets a brew into sneak-placed blocks. */
class TincturedMortarTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aCreatureStandingOnTheBrewedBlockGetsTheEffect() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.inventory().setOffHand(potion());
    rig.bench.player.setSneaking(true);
    rig.place(4, SignatureBench.Y - 1, 4, "stone");
    FakeLiving zombie = rig.zombie(4.5D, SignatureBench.Y, 4.5D);

    mortar.onTick();
    rig.bench.advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void placingWithoutSneakingSetsNoBrew() {
    TincturedMortar mortar = rig.learn(AbilitySlot.FIRST, 1, TincturedMortar.class);
    rig.bench.player.inventory().setOffHand(potion());
    rig.place(4, SignatureBench.Y - 1, 4, "stone");
    FakeLiving zombie = rig.zombie(4.5D, SignatureBench.Y, 4.5D);

    mortar.onTick();
    rig.bench.advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  private FakeItem potion() {
    FakeItem potion = FakeItem.of("splash_potion");
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(Id.minecraft("speed"), 200, 0))));
    return potion;
  }
}
