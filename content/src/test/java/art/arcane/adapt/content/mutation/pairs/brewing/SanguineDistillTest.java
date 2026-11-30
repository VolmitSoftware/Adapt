package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Trag'Oul, first ability: Sanguine Distill turns a blood globe into a raised brew. */
class SanguineDistillTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTragOul.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aBloodGlobeChargesTheNextBrewToRiseOneLevel() {
    bench.ability("brewing", "tragoul", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "tragoul", AbilitySlot.FIRST, SanguineDistill.class);
    pickGlobe();

    BrewEvent brew = brew();

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 3600, 1));
    assertThat(brew.results().get(1).data().has(SanguineDistill.SANGUINE)).isFalse();
  }

  @Test
  void theTopLevelRaisesThreeAndTheChargeIsSpent() {
    bench.ability("brewing", "tragoul", AbilitySlot.FIRST, 3);
    pickGlobe();

    BrewEvent first = brew();
    BrewEvent second = brew();

    assertThat(first.results()).allSatisfy((ItemRef potion) -> assertThat(potion.data().has(SanguineDistill.SANGUINE)).isTrue());
    assertThat(second.results().get(0).data().has(SanguineDistill.SANGUINE)).isFalse();
  }

  @Test
  void withoutAGlobeTheBrewStaysAsItIs() {
    bench.ability("brewing", "tragoul", AbilitySlot.FIRST, 3);

    BrewEvent brew = brew();

    assertThat(brew.results().get(0).data().has(SanguineDistill.SANGUINE)).isFalse();
  }

  private void pickGlobe() {
    FakeItemEntity globe = new FakeItemEntity(bench.player.location(), FakeItem.of("magma_cream"));
    globe.data().set(SanguineDistill.GLOBE, (byte) 1);
    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));
  }

  private BrewEvent brew() {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    List<ItemRef> results = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      results.add(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));
    }
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));
  }
}
