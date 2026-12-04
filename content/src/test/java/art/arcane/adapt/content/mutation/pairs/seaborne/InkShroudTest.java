package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeFields;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Stealth, first ability: Ink Shroud hides you in Ink Veil's cloud. */
class InkShroudTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theVeilTurnsYouInvisibleAndDropsAggro() {
    sea.ability(AbilitySlot.FIRST, 1, InkShroud.class);
    sea.monster(2D);
    SeaMob hunter = sea.bench.world.add(new SeaMob(Id.minecraft("husk"), new Loc(sea.bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    hunter.setTarget(sea.bench.player);

    hurt();

    assertThat(sea.bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
    assertThat(hunter.target()).isNull();
  }

  @Test
  void theDrawnCloudStillTurnsYouInvisible() {
    try (FakeFields fields = FakeFields.install()) {
      sea.ability(AbilitySlot.FIRST, 1, InkShroud.class);
      SeaMob monster = sea.monster(2D);

      sea.inWater(true);
      sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 1D,
          FinalDamage.IDENTITY));
      for (FakeFields.Opened field : fields.active()) {
        field.spec().onEnter().accept(field, monster);
      }
      sea.bench.advance(3);

      assertThat(fields.active()).isNotEmpty();
      assertThat(sea.bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
    }
  }

  @Test
  void withoutTheAbilityYouStayVisible() {
    sea.mutateOnly();
    sea.monster(2D);

    hurt();

    assertThat(sea.bench.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
  }

  private void hurt() {
    sea.inWater(true);
    sea.bench.adapt.post(new EntityDamageEvent(sea.bench.player, DamageCause.DROWNING, Id.minecraft("drown"), 1D,
        FinalDamage.IDENTITY));
    sea.bench.advance(3);
  }
}
