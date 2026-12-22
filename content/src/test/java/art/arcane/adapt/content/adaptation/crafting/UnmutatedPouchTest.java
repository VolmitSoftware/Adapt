package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.content.menu.RecordingSession;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Withdraw-only pages over a stored ledger. */
class UnmutatedPouchTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SAND = Id.minecraft("sand");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private final Map<Id, Integer> ledger = new LinkedHashMap<>();

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private Id register(String name) {
    Id ability = Id.adapt("pouch_test/" + name);
    UnmutatedPouch.page(ability, (PlayerRef p) -> {
      List<ItemRef> listed = new ArrayList<>();
      for (Map.Entry<Id, Integer> entry : ledger.entrySet()) {
        listed.add(new FakeItem(entry.getKey(), entry.getValue()));
      }
      return listed;
    }, (PlayerRef p, ItemRef item) -> {
      int held = ledger.getOrDefault(item.type(), 0);
      int removed = Math.min(held, item.amount());
      if (held - removed <= 0) {
        ledger.remove(item.type());
      } else {
        ledger.put(item.type(), held - removed);
      }
      return removed;
    });
    return ability;
  }

  @Test
  void pagesListsOnlyStoresThatHoldSomething() {
    Id ability = register("pages");

    assertThat(UnmutatedPouch.pages(player)).doesNotContain(ability);
    assertThat(UnmutatedPouch.menu(player, ability, 0)).isNull();
    assertThat(UnmutatedPouch.open(player, ability)).isFalse();

    ledger.put(DIRT, 5);
    assertThat(UnmutatedPouch.pages(player)).contains(ability);
    assertThat(UnmutatedPouch.menu(player, Id.adapt("pouch_test/unknown"), 0)).isNull();
  }

  @Test
  void withdrawHandsOverOneStackAndNeverMoreThanWasRemoved() {
    Id ability = register("withdraw");
    ledger.put(DIRT, 10_000);

    int given = UnmutatedPouch.withdraw(player, ability, new FakeItem(DIRT, 10_000));

    assertThat(given).isEqualTo(64);
    assertThat(ledger.get(DIRT)).isEqualTo(10_000 - 64);
    assertThat(player.inventory().contains(DIRT, 64)).isTrue();
    assertThat(player.inventory().contains(DIRT, 65)).isFalse();

    ledger.put(SAND, 3);
    assertThat(UnmutatedPouch.withdraw(player, ability, new FakeItem(SAND, 40))).isEqualTo(3);
    assertThat(player.inventory().contains(SAND, 3)).isTrue();
    assertThat(player.inventory().contains(SAND, 4)).isFalse();
  }

  @Test
  void withdrawTakesOnlyWhatFitsTheInventory() {
    Id ability = register("room");
    for (int slot = 0; slot < 36; slot++) {
      player.inventory().setItem(slot, new FakeItem(STONE, 64));
    }
    player.inventory().setItem(0, new FakeItem(DIRT, 60));
    ledger.put(DIRT, 100);

    assertThat(UnmutatedPouch.withdraw(player, ability, new FakeItem(DIRT, 100))).isEqualTo(4);
    assertThat(ledger.get(DIRT)).isEqualTo(96);
    assertThat(UnmutatedPouch.withdraw(player, ability, new FakeItem(DIRT, 100))).isZero();
    assertThat(ledger.get(DIRT)).isEqualTo(96);
  }

  @Test
  void clickingAnEntryWithdrawsAndClosesWhenTheStoreEmpties() {
    Id ability = register("menu");
    ledger.put(DIRT, 70);
    ledger.put(SAND, 2);

    ChestMenu menu = UnmutatedPouch.menu(player, ability, 0);

    assertThat(menu).isNotNull();
    List<Integer> entries = entries(menu);
    assertThat(entries).hasSize(2);
    RecordingSession session = new RecordingSession(player, menu);
    session.click(entries.get(1), ClickKind.LEFT);
    assertThat(ledger).doesNotContainKey(SAND);
    assertThat(session.updates()).hasSize(1);
    assertThat(entries(session.updates().getLast())).hasSize(1);

    session.click(entries(session.menu()).getFirst(), ClickKind.LEFT);
    session.click(entries(session.menu()).getFirst(), ClickKind.LEFT);
    assertThat(ledger).isEmpty();
    assertThat(player.inventory().contains(DIRT, 70)).isTrue();
    assertThat(session.isOpen()).isFalse();
  }

  private static List<Integer> entries(ChestMenu menu) {
    List<Integer> slots = new ArrayList<>();
    for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
      if (entry.getValue().meta().role() == MenuRole.ENTRY) {
        slots.add(entry.getKey());
      }
    }
    slots.sort(Integer::compareTo);
    return slots;
  }
}
