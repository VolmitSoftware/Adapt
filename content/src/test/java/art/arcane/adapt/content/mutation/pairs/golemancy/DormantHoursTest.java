package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.GrandOverseer;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemPacking;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.golem.item.DormantGolem;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;
import art.arcane.adapt.content.item.ChronoTimeBottle;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DormantHoursTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillChronos.class;
  }

  @Override
  String partner() {
    return "chronos";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aCarriedDormantGolemFillsYourBottle() {
    learn(1);
    rig.learn("chronos", TimeLord.class, 1);
    DormantHours hours = handler(DormantHours.class);
    ItemRef bottle = ChronoTimeBottle.withStoredSeconds(0D);
    bench.player.inventory().addItem(bottle);
    bench.player.inventory().addItem(dormant(bench.player.uuid()));

    hours.pulse(bench.player);

    ItemRef held = bench.player.inventory().contents().stream().filter((ItemRef item) -> item != null && ChronoTimeBottle.isBindableItem(item))
        .findFirst().orElseThrow();
    assertThat(ChronoTimeBottle.getStoredSeconds(held)).isCloseTo(10D / 60D, within(1.0E-6D));
  }

  @Test
  void withoutTimeLordAMutatedChronosBanksNothing() {
    learn(3);
    DormantHours hours = handler(DormantHours.class);
    bench.player.inventory().addItem(ChronoTimeBottle.withStoredSeconds(0D));
    bench.player.inventory().addItem(dormant(bench.player.uuid()));

    hours.pulse(bench.player);

    ItemRef held = bench.player.inventory().contents().stream().filter((ItemRef item) -> item != null && ChronoTimeBottle.isBindableItem(item))
        .findFirst().orElseThrow();
    assertThat(ChronoTimeBottle.getStoredSeconds(held)).isZero();
  }

  @Test
  void withoutADormantGolemNothingIsBanked() {
    learn(3);
    DormantHours hours = handler(DormantHours.class);
    bench.player.inventory().addItem(ChronoTimeBottle.withStoredSeconds(0D));

    hours.pulse(bench.player);

    ItemRef held = bench.player.inventory().contents().stream().filter((ItemRef item) -> item != null && ChronoTimeBottle.isBindableItem(item))
        .findFirst().orElseThrow();
    assertThat(ChronoTimeBottle.getStoredSeconds(held)).isZero();
  }

  @Test
  void bankingTimeLands() {
    MutationAdaptation ability = bench.ability("golemancy", partner(), slot(), 1);
    DormantHours hours = handler(DormantHours.class);
    bench.player.inventory().addItem(ChronoTimeBottle.withStoredSeconds(0D));
    bench.player.inventory().addItem(dormant(bench.player.uuid()));

    Outcome outcome = hours.run(new BlockUse(bench.player, ability, hours.getSlot(), 1, null, bench.player.location()));

    assertThat(outcome.landed()).isTrue();
  }

  @Test
  void aFullBottleDoesNotLand() {
    MutationAdaptation ability = bench.ability("golemancy", partner(), slot(), 1);
    DormantHours hours = handler(DormantHours.class);
    bench.player.inventory().addItem(ChronoTimeBottle.withStoredSeconds(300D));
    bench.player.inventory().addItem(dormant(bench.player.uuid()));

    Outcome outcome = hours.run(new BlockUse(bench.player, ability, hours.getSlot(), 1, null, bench.player.location()));

    assertThat(outcome.landed()).isFalse();
  }

  @Test
  void aMutatedGolemancerPacksGolemsThroughGrandOverseer() {
    learn(1);
    assertThat(GolemPacking.packs(bench.player)).isFalse();

    rig.learn("golemancy", GrandOverseer.class, 1);

    assertThat(GolemPacking.packs(bench.player)).isTrue();
  }

  private static ItemRef dormant(UUID owner) {
    return GolemItems.dormantGolem(new DormantGolem(new PackedGolem(UUID.randomUUID(), owner, "{}"), Id.minecraft("iron_block"),
        List.of(GolemCoreType.GUARDIAN), List.of(), 100D, 100D));
  }
}
