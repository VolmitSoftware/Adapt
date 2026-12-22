package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Iron Guard tells its parry listeners who was parried and how much damage the parry stopped. */
class IronGuardParryHookTest {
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
  void aParryTellsTheListenerTheAttackerAndTheStoppedDamage() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    List<String> told = new ArrayList<>();
    List<LivingRef> attackers = new ArrayList<>();
    Subscription listener = IronGuard.onParry((defender, attacker, damage) -> {
      told.add(defender.name() + ":" + damage);
      attackers.add(attacker);
    });

    raise();
    struck(8D);
    listener.cancel();

    assertThat(told).containsExactly("Brawler:8.0");
    assertThat(attackers).containsExactly(zombie);
  }

  @Test
  void aCancelledListenerAndAMissedParryAreNotTold() {
    kit.mutate("unarmed", "blocking");
    kit.learn("unarmed", "blocking", AbilitySlot.FIRST, 3);
    List<String> told = new ArrayList<>();
    Subscription listener = IronGuard.onParry((defender, attacker, damage) -> told.add("parry"));

    struck(8D);
    assertThat(told).isEmpty();

    listener.cancel();
    raise();
    struck(8D);

    assertThat(told).isEmpty();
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
