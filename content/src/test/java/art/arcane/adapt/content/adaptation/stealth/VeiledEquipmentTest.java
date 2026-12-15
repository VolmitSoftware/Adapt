package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VeiledEquipmentTest {
  private final ViewerHost viewers = mock(ViewerHost.class);
  private final List<Map<EquipmentSlot, ItemRef>> updates = new ArrayList<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer owner;

  @BeforeEach
  void start(@TempDir Path data) {
    platform = TestPlatform.builder(data).viewers(viewers).build();
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    owner = platform.player("Shade", 0, 61, 0);
    FakePlayer observer = platform.player("Observer", 2, 61, 0);
    adapt.join(owner);
    adapt.join(observer);
    owner.inventory().setMainHand(item("gunpowder"));
    owner.inventory().setOffHand(item("shield"));
    owner.inventory().setArmor(EquipmentSlot.CHEST, item("iron_chestplate"));
    when(viewers.trackingPlayers(owner)).thenReturn(List.of(owner, observer));
    doAnswer(call -> updates.add(call.getArgument(2))).when(viewers).sendEquipment(eq(observer), eq(owner), anyMap());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void hidingIsViewerOnlyAndLeavingCoverRestoresTheCurrentGear() {
    StealthVeil.veil(owner);
    assertThat(updates).hasSize(1);
    assertThat(updates.getFirst()).hasSize(6);
    assertThat(updates.getFirst().values()).allMatch(ItemRef::isEmpty);
    assertThat(owner.inventory().mainHand().type()).isEqualTo(Id.minecraft("gunpowder"));
    assertThat(owner.inventory().offHand().type()).isEqualTo(Id.minecraft("shield"));

    owner.inventory().setMainHand(item("apple"));
    stealth().veiledEquipment().changed(owner);
    platform.scheduler().advance(1);
    assertThat(updates).hasSize(2);
    assertThat(updates.getLast().values()).allMatch(ItemRef::isEmpty);
    StealthVeil.unveil(owner);
    platform.scheduler().advance(5);

    assertThat(updates).hasSize(3);
    Map<EquipmentSlot, ItemRef> restored = updates.getLast();
    assertThat(restored.get(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("apple"));
    assertThat(restored.get(EquipmentSlot.OFF_HAND).type()).isEqualTo(Id.minecraft("shield"));
    assertThat(restored.get(EquipmentSlot.CHEST).type()).isEqualTo(Id.minecraft("iron_chestplate"));
    verify(viewers, never()).sendEquipment(eq(owner), eq(owner), anyMap());
  }

  @Test
  void aLongerPotionSurvivesAndTheEquipmentMaskEndsWithTheSkill() {
    owner.addEffect(EffectInstance.of(StealthFx.hide(), 600, 1));
    assertThat(StealthVeil.veil(owner)).isFalse();
    assertThat(updates.getFirst().values()).allMatch(ItemRef::isEmpty);
    platform.scheduler().advance(40);
    assertThat(updates.getLast().get(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("gunpowder"));
    assertThat(owner.effect(StealthFx.hide()).durationTicks()).isEqualTo(600);
  }

  @Test
  void infiniteInvisibilityIsNeitherShortenedNorRemoved() {
    owner.addEffect(EffectInstance.of(StealthFx.hide(), EffectInstance.INFINITE, 0));
    assertThat(StealthVeil.veil(owner)).isFalse();
    assertThat(StealthVeil.apply(owner, 20, 0)).isFalse();
    StealthVeil.unveil(owner);
    platform.scheduler().advance(40);
    assertThat(owner.effect(StealthFx.hide()).durationTicks()).isEqualTo(EffectInstance.INFINITE);
    assertThat(updates.getLast().get(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("gunpowder"));
  }

  @Test
  void overlappingVeilsExtendOneMaskAndDispellingRestoresItOnce() {
    StealthVeil.apply(owner, 5, 0);
    platform.scheduler().advance(3);
    StealthVeil.apply(owner, 12, 0);
    platform.scheduler().advance(5);
    assertThat(updates).allMatch(update -> update.values().stream().allMatch(ItemRef::isEmpty));
    owner.removeEffect(StealthFx.hide());
    platform.scheduler().advance(1);
    int count = updates.size();
    assertThat(updates.getLast().get(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("gunpowder"));
    platform.scheduler().advance(20);
    assertThat(updates).hasSize(count);
  }

  @Test
  void logoutDiscardsScheduledRefreshesAndDisableRevealsOnlinePlayers() {
    StealthVeil.veil(owner);
    stealth().veiledEquipment().forget(owner);
    owner.removeEffect(StealthFx.hide());
    platform.scheduler().advance(5);
    assertThat(updates).hasSize(1);
    StealthVeil.veil(owner);
    stealth().veiledEquipment().close();
    assertThat(updates.getLast().get(EquipmentSlot.CHEST).type()).isEqualTo(Id.minecraft("iron_chestplate"));
  }

  private SkillStealth stealth() {
    return (SkillStealth) AdaptApi.content().skill(SkillStealth.ID).orElseThrow();
  }

  private ItemRef item(String type) {
    return platform.host().items().create(Id.minecraft(type));
  }
}
