package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Stealth, third ability: Shaded Brew deepens Lingering Brew's bonus in the dark. */
class ShadedBrewTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillStealth.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aDarkStandGrowsLingeringBrewsExtraLengthByAFifth() {
    bench.ability("brewing", "stealth", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "stealth", AbilitySlot.THIRD, ShadedBrew.class);

    BrewEvent brew = brew(stand(2), lingered());

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 4320, 0));
  }

  @Test
  void aPotionLingeringBrewDidNotTouchStaysPlain() {
    bench.ability("brewing", "stealth", AbilitySlot.THIRD, 3);

    BrewEvent brew = brew(stand(0), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")));

    assertThat(brew.results().get(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void aLitStandGivesNoExtra() {
    bench.ability("brewing", "stealth", AbilitySlot.THIRD, 3);

    BrewEvent brew = brew(stand(12), lingered());

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 4200, 0));
  }

  private ItemRef lingered() {
    ItemRef potion = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    Brews.setEffects(potion, List.of(EffectInstance.of(BrewTestKit.SPEED, 4200, 0)));
    return potion;
  }

  private BlockRef stand(int light) {
    BlockRef stand = mock(BlockRef.class);
    when(stand.lightLevel()).thenReturn(light);
    when(stand.type()).thenReturn(Id.minecraft("brewing_stand"));
    when(stand.center()).thenReturn(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D));
    when(stand.location()).thenReturn(new Loc(bench.world, 0D, SignatureBench.Y, 3D));
    BlockOwners.setOwner(stand, bench.player.uuid());
    return stand;
  }

  private BrewEvent brew(BlockRef stand, ItemRef potion) {
    return bench.adapt.post(new BrewEvent(stand, FakeItem.of("redstone"), List.of(), new ArrayList<>(List.of(potion)), 10, 0));
  }
}
