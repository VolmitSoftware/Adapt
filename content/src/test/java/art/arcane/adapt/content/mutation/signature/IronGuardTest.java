package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingCounterGuard;
import art.arcane.adapt.content.mutation.pairs.unarmed.UnarmedCueSpy;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Unarmed and Blocking fill the first ability slot with Iron Guard: a bare-hand parry. */
class IronGuardTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class, SkillBlocking.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void raisedEmptyHandsParryTheHitSendHalfBackAndLoadTheCounter() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    assertThat(kit.adaptation("unarmed", "blocking", AbilitySlot.FIRST).getSignature()).isInstanceOf(IronGuard.class);

    raise();
    EntityDamageByEntityEvent hit = struck(8D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(zombie.damageTaken()).isCloseTo(4D, within(0.001D));
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(kit.hit(player, zombie, 10D, false).damage()).isCloseTo(15.5D, within(0.001D));
    assertThat(kit.hit(player, zombie, 10D, false).damage()).isCloseTo(10D, within(0.001D));
    assertThat(player.heardSounds()).isNotEmpty();
  }

  @Test
  void eitherSkillMayLead() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 1);

    raise();

    assertThat(struck(8D).isCancelled()).isTrue();
  }

  @Test
  void nothingParriesWithoutTheLearnedAdaptation() {
    raise();
    assertThat(struck(8D).isCancelled()).isFalse();

    kit.mutate("unarmed", "blocking");
    raise();
    assertThat(struck(8D).isCancelled()).isFalse();
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aLoadedCounterIsLostWhenTheSignatureIsTurnedOff() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    raise();
    assertThat(struck(8D).isCancelled()).isTrue();

    kit.adaptation("unarmed", "blocking", AbilitySlot.FIRST).getSignature().getConfig().enabled = false;

    assertThat(kit.hit(player, zombie, 10D, false).damage()).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aSecondParryWaitsForTheCooldown() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);

    raise();
    assertThat(struck(8D).isCancelled()).isTrue();
    raise();

    assertThat(struck(8D).isCancelled()).isFalse();
  }

  @Test
  void spammingRaiseWithAWeaponOrAfterTheWindowDoesNotParry() throws InterruptedException {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 1);

    player.holding(FakeItem.tool("iron_sword", 250));
    raise();
    assertThat(struck(8D).isCancelled()).isFalse();

    player.holding(FakeItem.empty());
    raise();
    Thread.sleep(400L);
    assertThat(struck(8D).isCancelled()).isFalse();
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aParryWrapsTheFistForTheRiposteAndTheRiposteUnwrapsIt() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    IronGuard guard = (IronGuard) kit.adaptation("unarmed", "blocking", AbilitySlot.FIRST).getSignature();
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); MockedStatic<HudStatus> hud = mockStatic(HudStatus.class)) {
      raise();
      struck(8D);

      UnarmedCueSpy.Sent wrap = spy.named("riposte_wrap").get(0);
      assertThat(wrap.live()).isTrue();
      assertThat(wrap.args().integer("ticks", 0)).isEqualTo(60);
      hud.verify(() -> HudStatus.duration(eq(player.uuid()), eq(guard), anyLong(), eq(3000L)));

      kit.hit(player, zombie, 10D, false);

      assertThat(wrap.live()).isFalse();
      hud.verify(() -> HudStatus.clear(player.uuid(), guard, HudGlyph.DURATION));
    }
  }

  @Test
  void theReturnedBlowLandsAsARetortNotACounterGuardDischarge() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); MockedStatic<BlockingCounterGuard> counter = mockStatic(BlockingCounterGuard.class,
        CALLS_REAL_METHODS)) {
      raise();
      struck(8D);

      assertThat(spy.named("iron_retort")).singleElement().satisfies((UnarmedCueSpy.Sent retort) -> {
        assertThat(retort.at().y()).isCloseTo(zombie.location().y() + zombie.height() * 0.6D, within(0.001D));
        assertThat(retort.at().z()).isCloseTo(zombie.location().z() - 0.3D, within(0.001D));
      });
      counter.verify(() -> BlockingCounterGuard.reflectDischarge(any(), any(), any()), never());
    }
  }

  private void raise() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        platform.world().blockAt(0, 60, 1), BlockFace.UP, new Vec3(0.5D, 61D, 1.5D), UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent struck(double damage) {
    return adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
