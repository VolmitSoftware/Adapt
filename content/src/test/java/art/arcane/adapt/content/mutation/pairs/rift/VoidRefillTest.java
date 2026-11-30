package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Brewing, second ability: Void Refill drinks a matching ender chest potion when an effect ends. */
class VoidRefillTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id SWIFTNESS = Id.minecraft("swiftness");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
    bench.platform.host().potion(SWIFTNESS, EffectInstance.of(SPEED, 3600, 0));
    bench.platform.host().potion(STRENGTH, EffectInstance.of(STRENGTH, 3600, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anExpiredEffectIsRenewedFromAMatchingPotion() {
    bench.ability("rift", "brewing", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.SECOND, VoidRefill.class)).isNotNull();
    bench.player.enderChest().addItem(potion(SWIFTNESS));

    expire(EntityPotionEffectEvent.Cause.EXPIRATION);

    assertThat(bench.player.hasEffect(SPEED)).isTrue();
    assertThat(bench.player.enderChest().contains(GLASS_BOTTLE, 1)).isTrue();
  }

  @Test
  void aPotionWithoutTheEffectIsLeft() {
    bench.ability("rift", "brewing", AbilitySlot.SECOND, 3);
    bench.player.enderChest().addItem(potion(STRENGTH));

    expire(EntityPotionEffectEvent.Cause.EXPIRATION);

    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
    assertThat(bench.player.enderChest().contains(GLASS_BOTTLE, 1)).isFalse();
  }

  @Test
  void anEffectClearedByMilkIsNotRenewed() {
    bench.ability("rift", "brewing", AbilitySlot.SECOND, 3);
    bench.player.enderChest().addItem(potion(SWIFTNESS));

    expire(EntityPotionEffectEvent.Cause.MILK);

    assertThat(bench.player.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsThePotion() {
    bench.kit.mutate("rift", "brewing");
    bench.player.enderChest().addItem(potion(SWIFTNESS));

    expire(EntityPotionEffectEvent.Cause.EXPIRATION);

    assertThat(bench.player.hasEffect(SPEED)).isFalse();
  }

  private static FakeItem potion(Id type) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(type));
    return potion;
  }

  private void expire(EntityPotionEffectEvent.Cause cause) {
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, SPEED, EffectInstance.of(SPEED, 0, 0), null,
        EntityPotionEffectEvent.Action.REMOVED, cause));
    bench.advance(1);
  }
}
