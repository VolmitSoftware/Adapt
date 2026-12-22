package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Hunter, third ability: Siphon Focus turns focused hits into a siphoned book. */
class SiphonFocusTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void twoFocusedHitsAtHalfChanceEachSiphonABook() {
    learn(1);
    SiphonFocus focus = bench.handler("enchanting", "hunter", AbilitySlot.THIRD, SiphonFocus.class);
    focus.getConfig().chancePerStackByLevel = new double[]{0.5D, 0.5D, 0.5D};
    focus.getConfig().maximumChance = 1D;

    assertThat(books(killAfter(2))).isEqualTo(1);
  }

  @Test
  void eachFocusedHitNotchesTheTallyForTheAttackerAlone() {
    learn(1);
    List<AdaptEffectEvent> notches = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.ATTACH && Id.adapt("enchanting/siphon_notch").equals(event.cue())) {
        notches.add(event);
      }
    });
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165).enchant("protection", 3));

    for (int i = 0; i < 3; i++) {
      Moves.hit(bench, bench.player, zombie, 1D);
    }

    assertThat(notches).extracting((AdaptEffectEvent event) -> event.args().integer("stacks", 0)).containsExactly(1, 2, 3);
    assertThat(notches).allSatisfy((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().entity("victim", null)).isEqualTo(zombie.uuid());
    });
  }

  @Test
  void eachHitCountsForMoreAtTheTopLevel() {
    learn(3);
    SiphonFocus focus = bench.handler("enchanting", "hunter", AbilitySlot.THIRD, SiphonFocus.class);

    assertThat(focus.getConfig().chancePerStackByLevel[2]).isGreaterThan(focus.getConfig().chancePerStackByLevel[0]);
  }

  @Test
  void anUnfocusedKillGivesNoBook() {
    learn(3);
    SiphonFocus focus = bench.handler("enchanting", "hunter", AbilitySlot.THIRD, SiphonFocus.class);
    focus.getConfig().chancePerStackByLevel = new double[]{1D, 1D, 1D};
    focus.getConfig().maximumChance = 1D;

    assertThat(books(killAfter(0))).isZero();
  }

  /**
   * Learns Siphon Focus at {@code level} and turns off Arcane Siphon's books: the mutated page keeps Arcane Siphon,
   * whose chance books would land in the same count.
   */
  private void learn(int level) {
    bench.ability("enchanting", "hunter", AbilitySlot.THIRD, level);
    EnchantingArcaneSiphon siphon = PairAbility.owned(EnchantingArcaneSiphon.ID, EnchantingArcaneSiphon.class);
    assertThat(siphon).isNotNull();
    assertThat(PlayerPreferences.set(siphon, bench.profile, EnchantingArcaneSiphon.BOOKS, CommonPreferences.Toggle.OFF)).isTrue();
  }

  private int books(EntityDeathEvent death) {
    Id book = Id.minecraft("enchanted_book");
    return bench.count(book) + (int) death.drops().stream().filter((ItemRef item) -> item.type().equals(book)).count();
  }

  private EntityDeathEvent killAfter(int hits) {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165).enchant("protection", 3));
    for (int i = 0; i < hits; i++) {
      Moves.hit(bench, bench.player, zombie, 1D);
    }
    return Moves.death(bench, zombie, bench.player, 5);
  }
}
