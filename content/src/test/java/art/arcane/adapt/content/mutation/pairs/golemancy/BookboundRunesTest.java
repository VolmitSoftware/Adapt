package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BookboundRunesTest extends GolemAbilityTest {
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
    return AbilitySlot.SECOND;
  }

  @Test
  void aStrongBookRaisesTheRuneATier() {
    learn(1);
    assertThat(handler(BookboundRunes.class)).isNotNull();
    bench.player.holding(GolemItems.rune(new GolemRune(GolemRuneType.SWIFTNESS, 1)));
    bench.player.inventory().setOffHand(book(3));
    bench.player.setSneaking(true);

    use();

    assertThat(GolemItems.runeOf(bench.player.inventory().mainHand()).orElseThrow().tier()).isEqualTo(2);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aClickAtTheSkyWorksThoughTheServerDeniesTheMissingBlock() {
    learn(1);
    bench.player.holding(GolemItems.rune(new GolemRune(GolemRuneType.SWIFTNESS, 1)));
    bench.player.inventory().setOffHand(book(3));
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(1);

    assertThat(GolemItems.runeOf(bench.player.inventory().mainHand()).orElseThrow().tier()).isEqualTo(2);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void aWeakBookIsRefusedAtTheFirstLevel() {
    learn(1);
    bench.player.holding(GolemItems.rune(new GolemRune(GolemRuneType.SWIFTNESS, 1)));
    bench.player.inventory().setOffHand(book(1));
    bench.player.setSneaking(true);

    use();

    assertThat(GolemItems.runeOf(bench.player.inventory().mainHand()).orElseThrow().tier()).isEqualTo(1);
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Book enchantment too weak"));
  }

  @Test
  void aRuneAtItsHighestTierIsRefusedAndKeepsTheBook() {
    learn(3);
    bench.player.holding(GolemItems.rune(new GolemRune(GolemRuneType.SWIFTNESS, GolemRuneType.MAX_TIER)));
    bench.player.inventory().setOffHand(book(3));
    bench.player.setSneaking(true);

    use();

    assertThat(bench.player.inventory().offHand().isEmpty()).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Rune is at its highest tier"));
  }

  private static FakeItem book(int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("sharpness"), level);
    return book;
  }

  private void use() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(1);
  }
}
