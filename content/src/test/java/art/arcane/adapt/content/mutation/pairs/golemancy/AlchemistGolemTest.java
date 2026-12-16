package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AlchemistGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBrewing.class;
  }

  @Override
  String partner() {
    return "brewing";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aSorterBesideAStandCollectsPotionsAndLoadsWater() {
    learn(1);
    AlchemistGolem alchemist = handler(AlchemistGolem.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, potion("water"));
    BlockPos at = new BlockPos(4, SignatureBench.Y, 1);
    bench.world.set(at.x(), at.y(), at.z(), "brewing_stand");
    FakeBrewingStand stand = bench.world.brewingStand(at);
    stand.setBottle(0, potion("swiftness"));

    alchemist.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.contents().stream().anyMatch((ItemRef item) -> item != null && !item.isEmpty()
        && Id.minecraft("swiftness").equals(item.potionContents().map(PotionContents::potion).orElse(null)))).isTrue();
    assertThat(stand.bottle(0).potionContents().map(PotionContents::potion).orElse(null)).isEqualTo(Id.minecraft("water"));
  }

  @Test
  void aPartialDepositLeavesOnlyTheUnmovedPotionsOnTheStand() {
    learn(1);
    AlchemistGolem alchemist = handler(AlchemistGolem.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem stored = potion("swiftness");
    stored.setAmount(63);
    chest.setItem(0, stored);
    for (int slot = 1; slot < chest.size(); slot++) {
      chest.setItem(slot, FakeItem.of("stone"));
    }
    BlockPos at = new BlockPos(4, SignatureBench.Y, 1);
    bench.world.set(at.x(), at.y(), at.z(), "brewing_stand");
    FakeBrewingStand stand = bench.world.brewingStand(at);
    FakeItem brewed = potion("swiftness");
    brewed.setAmount(3);
    stand.setBottle(0, brewed);

    alchemist.pulse(bench.player);
    bench.advance(2);

    assertThat(chest.item(0).amount()).isEqualTo(64);
    assertThat(stand.bottle(0).amount()).isEqualTo(2);
    assertThat(stand.bottle(0).isSimilar(brewed)).isTrue();
  }

  @Test
  void aStandTheOwnerMayNotOpenIsLeftAlone() {
    learn(1);
    AlchemistGolem alchemist = handler(AlchemistGolem.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    BlockPos at = new BlockPos(4, SignatureBench.Y, 1);
    bench.world.set(at.x(), at.y(), at.z(), "brewing_stand");
    FakeBrewingStand stand = bench.world.brewingStand(at);
    stand.setBottle(0, potion("swiftness"));
    Protector claim = new LockedContainers();
    AdaptApi.protection().register(claim);
    try {
      alchemist.pulse(bench.player);
      bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(stand.bottle(0).potionContents().map(PotionContents::potion).orElse(null)).isEqualTo(Id.minecraft("swiftness"));
    assertThat(chest.contents().stream().noneMatch((ItemRef item) -> item != null && !item.isEmpty())).isTrue();
  }

  /** A claim that keeps others out of its containers. */
  private static final class LockedContainers implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.ACCESS_CHEST;
    }
  }

  private static FakeItem potion(String type) {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft(type)));
    return potion;
  }
}
