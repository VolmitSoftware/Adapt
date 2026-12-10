package art.arcane.adapt.platform.event;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EntityDamageEventTest {
  @Test
  void aBaseDamagePastTheLargestFloatIsDealtAsTheLargestFloat() {
    EntityDamageEvent kill = new EntityDamageEvent(Stubs.player(), DamageCause.KILL, Id.minecraft("generic_kill"),
        Float.MAX_VALUE, FinalDamage.IDENTITY);

    kill.setDamage(Float.MAX_VALUE * 1.25D);

    assertEquals(Float.MAX_VALUE, (float) kill.damage());
  }
}
