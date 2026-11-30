package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.when;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EssenceShelvesTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillEnchanting.class;
  }

  @Override
  String partner() {
    return "enchanting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aGathererWithEssenceNearTheTableBoostsTheOffers() {
    learn(1);
    assertThat(handler(EssenceShelves.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    when(golem.state().essencePoints()).thenReturn(18);
    List<EnchantOffer> offers = offers();

    bench.adapt.post(enchant(offers));

    assertThat(offers.getFirst().cost()).isNotEqualTo(1);
  }

  @Test
  void aGathererWithoutEssenceLeavesTheOffers() {
    learn(3);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 3.5D, 0.5D);
    List<EnchantOffer> offers = offers();

    bench.adapt.post(enchant(offers));

    assertThat(offers.getFirst().cost()).isEqualTo(1);
  }

  private static List<EnchantOffer> offers() {
    List<EnchantOffer> offers = new ArrayList<>();
    offers.add(new EnchantOffer(Id.minecraft("sharpness"), 1, 1));
    offers.add(new EnchantOffer(Id.minecraft("sharpness"), 1, 5));
    offers.add(new EnchantOffer(Id.minecraft("sharpness"), 2, 10));
    return offers;
  }

  private PrepareItemEnchantEvent enchant(List<EnchantOffer> offers) {
    bench.world.set(2, SignatureBench.Y, 2, "enchanting_table");
    return new PrepareItemEnchantEvent(bench.player, bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 2)), FakeItem.of("iron_sword"), 0, offers);
  }
}
