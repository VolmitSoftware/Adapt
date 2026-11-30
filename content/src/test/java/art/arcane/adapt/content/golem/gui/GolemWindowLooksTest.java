package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.RecordedLooks;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class GolemWindowLooksTest {
  @TempDir
  Path dataFolder;

  @Test
  void theHomeChestAndCarriedControlsCarryTheirLookNumbers() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    Map<String, ItemRef> stamped = new LinkedHashMap<>();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon());
         MockedStatic<ItemArt> art = mockStatic(ItemArt.class, CALLS_REAL_METHODS)) {
      RecordedLooks looks = RecordedLooks.install();
      art.when(() -> ItemArt.modelledWithLook(anyString(), any(Id.class), any(String[].class))).thenAnswer(call -> {
        ItemRef made = (ItemRef) call.callRealMethod();
        stamped.put(call.getArgument(0), made);
        return made;
      });
      GolemElement chest = GolemTheme.element("golem-chest", GolemGui.HOME_CHEST_LOOK, Id.minecraft("chest"), "gui", "golemancy", "chest");
      GolemElement carried = GolemTheme.element("golem-carried", GolemGui.CARRIED_LOOK, Id.minecraft("chest"), "gui", "golemancy", "carried");

      ItemRef chestStack = stamped.get(GolemGui.HOME_CHEST_LOOK);
      ItemRef carriedStack = stamped.get(GolemGui.CARRIED_LOOK);
      assertThat(looks.number(chestStack)).isEqualTo(ItemLooks.number("golemancy-home-chest")).isNotZero();
      assertThat(looks.number(carriedStack)).isEqualTo(ItemLooks.number("golemancy-carried")).isNotZero();
      assertThat(looks.look(chestStack).material()).isEqualTo(chest.getMaterial());
      assertThat(looks.look(carriedStack).material()).isEqualTo(carried.getMaterial());
    }
  }
}
