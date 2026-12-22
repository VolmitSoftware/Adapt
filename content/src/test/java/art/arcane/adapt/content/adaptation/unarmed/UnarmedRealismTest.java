package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.mutation.pairs.unarmed.UnarmedCueSpy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** What Power and Second Wind show: a HUD toggle in place of a fist aura, and kills marked where the blow landed. */
class UnarmedRealismTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class));
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type) {
    A adaptation = bench.registry.getSkill("unarmed").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, 3);
    return adaptation;
  }

  private void kill() {
    bench.kit.hit(bench.player, zombie, 1D, false);
    zombie.setLastDamage(new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return bench.player;
      }

      @Override
      public double finalDamage() {
        return 1D;
      }
    });
    zombie.setDead(true);
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));
  }

  private void hold(int slot) {
    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, slot));
  }

  @Test
  void powerLightsItsToggleOnceWhileBareHandedAndClearsItWhenArmed() {
    UnarmedPower power = learn(UnarmedPower.class);
    bench.player.inventory().setItem(1, FakeItem.tool("iron_sword", 250));
    try (MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      hold(0);
      hold(0);
      hud.verify(() -> HudStatus.toggle(bench.player.uuid(), power, true));

      hold(1);

      hud.verify(() -> HudStatus.clear(bench.player.uuid(), power, HudGlyph.TOGGLE));
    }
  }

  @Test
  void powerNeverShowsAnAuraLayer() {
    learn(UnarmedPower.class);
    try (MockedStatic<UnarmedFx> fx = mockStatic(UnarmedFx.class, org.mockito.Mockito.CALLS_REAL_METHODS);
         MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      hold(0);

      fx.verify(() -> UnarmedFx.layer(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(),
          org.mockito.ArgumentMatchers.anyInt(), any()), never());
      hud.verify(() -> HudStatus.toggle(any(), any(), anyBoolean()));
    }
  }

  @Test
  void aPowerKillIsMarkedWhereTheBlowLandedAndPlainViewersSeeNoSouls() {
    learn(UnarmedPower.class);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      kill();

      assertThat(spy.named("power_kill")).singleElement().satisfies((UnarmedCueSpy.Sent mark) -> {
        assertThat(mark.at()).isEqualTo(FxAnchors.contact(zombie, bench.player.location()));
        assertThat(mark.args().has("direction")).isTrue();
      });
    }
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("soul")));
  }

  @Test
  void aSecondWindIsHeardWithoutTheLevelUpChord() {
    learn(UnarmedSecondWind.class);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      kill();

      assertThat(spy.named("second_wind")).hasSize(1);
    }
    assertThat(bench.player.heardSounds()).doesNotContain(Sounds.ENTITY_PLAYER_LEVELUP);
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("wax_on")));
  }
}
