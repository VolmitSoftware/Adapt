package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Herbalism leading Tragoul, first ability: Grave Compost takes remains and globes into a Compost Cascade. */
class GraveCompostTest {
  private static final DataKey<Byte> GLOBE = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);
  private static final Id FLESH = Id.minecraft("rotten_flesh");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void rottenFleshOnTheGroundFillsTheComposter() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    ItemEntityRef flesh = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D), new FakeItem(Id.minecraft("rotten_flesh"), 4));

    HerbalismG4Tests.click(bench, composter);

    assertThat(flesh.isValid()).isFalse();
    assertThat(HerbalismG4Parts.level(composter)).isPositive();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void removedRemainsFlyIntoTheBinInTenTicksAtMostFourAtATime() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    for (int i = 0; i < 6; i++) {
      bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D + i * 0.2D), new FakeItem(FLESH, i + 1));
    }

    try (HerbalismFlightLog flights = new HerbalismFlightLog(); HerbalismCueSpy spy = new HerbalismCueSpy()) {
      HerbalismG4Tests.click(bench, composter);

      assertThat(flights.all()).hasSize(4).allSatisfy((HerbalismFlightLog.Flight flight) -> {
        assertThat(flight.item().amount()).isEqualTo(1);
        assertThat(flight.spec().travelTicks()).isEqualTo(10);
        assertThat(flight.to().y()).isEqualTo(SignatureBench.Y + 0.5D + 0.45D);
      });
      assertThat(flights.all()).extracting((HerbalismFlightLog.Flight flight) -> flight.from().z())
          .containsExactly(1.5D, 1.3D, 1.1D, 0.9D);
      assertThat(spy.named("grave_compost")).singleElement()
          .satisfies((HerbalismCueSpy.Sent sent) -> assertThat(sent.args().integer("globes", -1)).isZero());
      assertThat(spy.sent("compost_fill")).isFalse();
    }
  }

  @Test
  void inventoryFleshFliesFromTheHand() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.player.inventory().setItem(5, flesh(4));

    try (HerbalismFlightLog flights = new HerbalismFlightLog()) {
      HerbalismG4Tests.click(bench, composter);

      assertThat(flights.all()).singleElement().satisfies((HerbalismFlightLog.Flight flight) -> {
        assertThat(flight.item().type()).isEqualTo(FLESH);
        assertThat(flight.from().y()).isGreaterThan(bench.player.location().y() + 0.5D);
      });
    }
  }

  @Test
  void theTopLevelUsesItsOwnStagesPerGlobe() {
    learn(3);
    bench.handler("herbalism", "tragoul", AbilitySlot.FIRST, GraveCompost.class).getConfig().stagesPerGlobeByLevel =
        new int[]{1, 2, 3};
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.world.set(new BlockPos(3, SignatureBench.Y, 2), FakeBlockState.of("wheat").with("age", "0"));
    globe();

    HerbalismG4Tests.click(bench, composter);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 2).state().age()).isEqualTo(3);
  }

  @Test
  void theFirstLevelGrowsTwoStagesPerGlobe() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.world.set(new BlockPos(3, SignatureBench.Y, 2), FakeBlockState.of("wheat").with("age", "0"));
    globe();

    HerbalismG4Tests.click(bench, composter);

    assertThat(bench.world.blockAt(3, SignatureBench.Y, 2).state().age()).isEqualTo(2);
  }

  @Test
  void rottenFleshInTheInventoryFillsTheComposter() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.player.inventory().setItem(5, flesh(16));

    HerbalismG4Tests.click(bench, composter);

    assertThat(HerbalismG4Parts.level(composter)).isEqualTo(8);
    assertThat(bench.count(FLESH)).isZero();
  }

  @Test
  void onlyWhatFitsIsTaken() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 6);
    bench.player.inventory().setItem(5, flesh(16));

    HerbalismG4Tests.click(bench, composter);

    assertThat(HerbalismG4Parts.level(composter)).isEqualTo(8);
    assertThat(bench.count(FLESH)).isEqualTo(12);
  }

  @Test
  void bonesInTheInventoryAreKept() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.player.inventory().setItem(5, new FakeItem(Id.minecraft("bone"), 8));

    HerbalismG4Tests.click(bench, composter);

    assertThat(HerbalismG4Parts.level(composter)).isZero();
    assertThat(bench.count(Id.minecraft("bone"))).isEqualTo(8);
  }

  @Test
  void withTheCascadeInventoryPreferenceOffTheFleshStays() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    bench.player.inventory().setItem(5, flesh(16));
    assertThat(PlayerPreferences.set(bench.kit.registry().getAdaptation(HerbalismCompostCascade.ID), bench.profile,
        HerbalismCompostCascade.INVENTORY, CommonPreferences.Toggle.OFF)).isTrue();

    HerbalismG4Tests.click(bench, composter);

    assertThat(HerbalismG4Parts.level(composter)).isZero();
    assertThat(bench.count(FLESH)).isEqualTo(16);
  }

  @Test
  void withNothingToTakeItMisses() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);

    HerbalismG4Tests.click(bench, composter);

    assertThat(HerbalismG4Parts.level(composter)).isZero();
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void fleshOnTheGroundThePlayerMayNotPickUpIsLeft() {
    learn(1);
    BlockRef composter = HerbalismG4Tests.composter(bench, 0);
    ItemEntityRef flesh = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D), flesh(4));

    try (MockedStatic<ProtectionProbes> probes = mockStatic(ProtectionProbes.class, CALLS_REAL_METHODS)) {
      probes.when(() -> ProtectionProbes.attemptItemPickup(any(PlayerRef.class), any(ItemEntityRef.class), anyInt()))
          .thenReturn(false);
      HerbalismG4Tests.click(bench, composter);
    }

    assertThat(flesh.isValid()).isTrue();
    assertThat(HerbalismG4Parts.level(composter)).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "tragoul", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "tragoul", AbilitySlot.FIRST, GraveCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
  }

  private static FakeItem flesh(int amount) {
    return new FakeItem(FLESH, amount);
  }

  private void globe() {
    ItemEntityRef globe = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y, 0.5D), new FakeItem(Id.minecraft("snowball"), 1));
    globe.data().set(GLOBE, (byte) 1);
  }
}
