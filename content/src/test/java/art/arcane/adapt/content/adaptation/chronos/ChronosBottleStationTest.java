package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.FurnaceRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChronosBottleStationTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private ChronosBottle bottle;

  @BeforeEach
  void start() throws Exception {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of());
    ChronosTimeInABottle adaptation = TestContent.adaptation(Id.adapt("chronos"), ChronosTimeInABottle::new);
    Field field = ChronosTimeInABottle.class.getDeclaredField("bottle");
    field.setAccessible(true);
    bottle = (ChronosBottle) field.get(adaptation);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aFullBottleNeverLeavesABrewAtZeroWhichWouldRestartIt() throws Exception {
    BrewingStandRef stand = mock(BrewingStandRef.class);
    when(stand.brewingTime()).thenReturn(100);

    invoke("accelerateBrewingStand", BrewingStandRef.class, stand);

    verify(stand).setBrewingTime(intThat((Integer ticks) -> ticks >= 1));
  }

  @Test
  void aBrewOneTickFromDoneIsLeftAlone() throws Exception {
    BrewingStandRef stand = mock(BrewingStandRef.class);
    when(stand.brewingTime()).thenReturn(1);

    invoke("accelerateBrewingStand", BrewingStandRef.class, stand);

    verify(stand, never()).setBrewingTime(anyInt());
  }

  @Test
  void aFullBottleStopsASmeltOneTickShortOfTheTotal() throws Exception {
    FurnaceRef furnace = mock(FurnaceRef.class);
    when(furnace.smelting()).thenReturn(FakeItem.of("iron_ore"));
    when(furnace.cookTimeTotal()).thenReturn(200);
    when(furnace.cookTime()).thenReturn(150);

    invoke("accelerateFurnace", FurnaceRef.class, furnace);

    verify(furnace).setCookTime(intThat((Integer ticks) -> ticks <= 199));
  }

  private void invoke(String name, Class<?> type, Object station) throws Exception {
    Method method = ChronosBottle.class.getDeclaredMethod(name, type, double.class, int.class);
    method.setAccessible(true);
    method.invoke(bottle, station, 100_000D, 5);
  }
}
