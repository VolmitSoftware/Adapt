package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, third ability: Snaring Wall roots creatures that reach a planted Living Wall. */
class SnaringWallTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private LivingWall wall;
  private double endX;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    wall = hunter.bench.upgrade("blocking", LivingWall.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  private void plant() {
    FakePlayer player = hunter.bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    hunter.bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    hunter.bench.advance(25);
    player.setSneaking(false);
    hunter.bench.adapt.post(new PlayerToggleSneakEvent(player, false));
    player.setBlocking(false);
    LivingWall.Span span = wall.span(player.uuid());
    assertThat(span).isNotNull();
    endX = span.blocks().stream().mapToInt(BlockRef::x).max().orElseThrow() + 1D;
  }

  private void tick() {
    hunter.tick(AbilitySlot.THIRD);
  }

  @Test
  void aCreatureAtTheFarFaceIsRootedAndPutOnTheBloodTrail() {
    learn(1);
    plant();
    HunterMob zombie = hunter.zombie(0.5D, 4.0D);

    tick();

    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();
  }

  @Test
  void aCreatureAtTheNearFaceOrAnEndIsRootedToo() {
    learn(1);
    plant();
    HunterMob near = hunter.zombie(0.5D, 0.5D);
    HunterMob end = hunter.zombie(endX + 1.5D, 2.5D);

    tick();

    assertThat(Roots.rooted(near)).isTrue();
    assertThat(Roots.rooted(end)).isTrue();
  }

  @Test
  void aCreatureBeyondTheBandIsLeftAlone() {
    learn(1);
    plant();
    HunterMob far = hunter.zombie(0.5D, 7.5D);
    HunterMob wide = hunter.zombie(endX + 4.5D, 2.5D);

    tick();

    assertThat(Roots.rooted(far)).isFalse();
    assertThat(Roots.rooted(wide)).isFalse();
  }

  @Test
  void eachCreatureIsSnaredOnlyOncePerWall() {
    learn(1);
    plant();
    HunterMob zombie = hunter.zombie(0.5D, 3.5D);
    tick();
    Roots.release(zombie);

    tick();

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aHitOnARootedCreatureAddsAnExtraApexStack() {
    learn(1);
    ApexPredator apex = hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    plant();
    HunterMob held = hunter.zombie(0.5D, 3.5D);
    HunterMob free = hunter.zombie(-3.5D, -6.5D);
    tick();

    hunter.hit(held, 1D);
    hunter.hit(held, 1D);
    int heldStacks = apex.ramps.stacks(hunter.bench.player.uuid(), held.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    hunter.hit(free, 1D);
    hunter.hit(free, 1D);
    int freeStacks = apex.ramps.stacks(hunter.bench.player.uuid(), free.uuid(), apex.getDecayMillis(), System.currentTimeMillis());

    assertThat(heldStacks).isEqualTo(freeStacks + 1);
  }

  @Test
  void eachSnareCutsTheNextWallCooldownUpToHalfOfIt() throws ReflectiveOperationException {
    learn(1);
    plant();
    hunter.zombie(0.5D, 3.5D);
    tick();
    assertThat(cut()).isEqualTo(2_000L);

    for (int i = 0; i < 30; i++) {
      hunter.zombie(-2.5D + (i % 5), 3.5D + (i / 5));
    }
    tick();

    assertThat(cut()).isLessThan(30 * 2_000L);
    assertThat(cut()).isGreaterThan(2_000L);
  }

  @Test
  void bossesAreNeverRootedAndNothingHappensWithoutAWall() {
    learn(1);
    HunterMob early = hunter.zombie(0.5D, 3.5D);
    tick();
    assertThat(Roots.rooted(early)).isFalse();

    plant();
    HunterMob warden = hunter.mob("warden", 0.5D, 3.5D, EntityTrait.MONSTER);
    tick();

    assertThat(Roots.rooted(warden)).isFalse();
  }

  @Test
  void aLevelChangeLengthensTheRoot() {
    learn(1);
    plant();
    HunterMob first = hunter.zombie(0.5D, 3.5D);
    tick();
    hunter.bench.advance(70);
    boolean freeAtLevelOne = !Roots.rooted(first);

    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob second = hunter.zombie(1.5D, 3.5D);
    tick();
    hunter.bench.advance(70);

    assertThat(freeAtLevelOne).isTrue();
    assertThat(Roots.rooted(second)).isTrue();
  }

  @SuppressWarnings("unchecked")
  private long cut() throws ReflectiveOperationException {
    Field field = LivingWall.class.getDeclaredField("cooldownCuts");
    field.setAccessible(true);
    return ((Map<UUID, Long>) field.get(wall)).getOrDefault(hunter.bench.player.uuid(), 0L);
  }
}
