package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Bukkit121RemoveCauseTest {
  @Test
  void aLivingDeathStaysADeath() {
    assertEquals(EntityRemoveEvent.Cause.DEATH,
        Bukkit121Translations.removeCause(org.bukkit.event.entity.EntityRemoveEvent.Cause.DEATH, true));
  }

  @Test
  void aKilledItemIsDestroyed() {
    assertEquals(EntityRemoveEvent.Cause.DESTROYED,
        Bukkit121Translations.removeCause(org.bukkit.event.entity.EntityRemoveEvent.Cause.DEATH, false));
  }

  @Test
  void theVoidMapsToOutOfWorld() {
    assertEquals(EntityRemoveEvent.Cause.OUT_OF_WORLD,
        Bukkit121Translations.removeCause(org.bukkit.event.entity.EntityRemoveEvent.Cause.OUT_OF_WORLD, false));
  }

  @Test
  void aMissingCauseIsUnknown() {
    assertEquals(EntityRemoveEvent.Cause.UNKNOWN, Bukkit121Translations.removeCause(null, true));
  }
}
