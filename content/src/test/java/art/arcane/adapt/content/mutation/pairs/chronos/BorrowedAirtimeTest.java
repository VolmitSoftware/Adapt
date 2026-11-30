package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Agility, first ability: Borrowed Airtime rearms Air Dash on a drift pulse. */
class BorrowedAirtimeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDriftPulseRearmsOneSpentChargePerAirtime() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 1);
    WatchBench.drift(bench);
    AgilityAirDash dash = Objects.requireNonNull(PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class));
    dash.chargesUsed.put(bench.player.uuid(), 2);

    pulse();
    pulse();

    assertThat(dash.chargesUsed.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void theTopLevelRearmsTwo() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 3);
    WatchBench.drift(bench);
    AgilityAirDash dash = Objects.requireNonNull(PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class));
    dash.chargesUsed.put(bench.player.uuid(), 2);

    pulse();
    pulse();
    pulse();

    assertThat(dash.chargesUsed.get(bench.player.uuid())).isZero();
  }

  private void pulse() {
    EffectInstance slow = EffectInstance.of(Id.minecraft("slow_falling"), 15, 0);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, slow.type(), null, slow,
        EntityPotionEffectEvent.Action.CHANGED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
