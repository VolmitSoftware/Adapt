package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Hunter, second ability: Leash Ivy tethers quarry ramped to 3 Apex Predator stacks. */
class LeashIvyTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer player;
  private RecordingGlow glow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
    player = bench.player;
    glow = new RecordingGlow();
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "hunter", AbilitySlot.SECOND, level);
    bench.upgrade("hunter", ApexPredator.class, 1);
  }

  private HerbalismMob mob(String type, double x, EntityTrait... traits) {
    HerbalismMob mob = bench.world.add(new HerbalismMob(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  private void hits(HerbalismMob target, int count) {
    for (int i = 0; i < count; i++) {
      bench.kit.hit(player, target, 1D, false);
    }
  }

  @SuppressWarnings("unchecked")
  private static void stacked(PlayerRef owner, LivingRef target, int stacks) throws ReflectiveOperationException {
    Field field = ApexPredator.class.getDeclaredField("STACK_LISTENERS");
    field.setAccessible(true);
    for (ApexPredator.StackListener listener : List.copyOf((List<ApexPredator.StackListener>) field.get(null))) {
      listener.stacked(owner, target, stacks);
    }
  }

  /** Moves {@code mob} {@code away} blocks along x from where it was caught and lets one tether tick run. */
  private void flee(HerbalismMob mob, double away) {
    Loc at = mob.location();
    mob.moveTo(new Loc(bench.world, at.x() + away, at.y(), at.z()));
    bench.advance(2);
  }

  private static boolean yanked(HerbalismMob mob) {
    return mob.velocity().x() < 0D && mob.hasEffect(SLOWNESS);
  }

  @Test
  void threeRampedHitsTetherTheQuarryAndOutlineItForTheOwner() {
    learn(1);
    HerbalismMob witch = mob("witch", 2.5D);

    hits(witch, 2);
    boolean early = glow.viewersOf(witch).contains(player.uuid());
    hits(witch, 1);

    assertThat(early).isFalse();
    assertThat(glow.viewersOf(witch)).containsExactly(player.uuid());
  }

  @Test
  void quarryPastTheTetherIsPulledBackAndSlowed() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob witch = mob("witch", 2.5D);
    stacked(player, witch, 3);

    flee(witch, 9D);

    assertThat(yanked(witch)).isTrue();
  }

  @Test
  void levelThreeShortensTheTether() throws ReflectiveOperationException {
    learn(3);
    HerbalismMob near = mob("witch", 2.5D);
    stacked(player, near, 3);

    flee(near, 7D);

    assertThat(yanked(near)).isTrue();
  }

  @Test
  void quarryInsideTheTetherRunsFree() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob witch = mob("witch", 2.5D);
    stacked(player, witch, 3);

    flee(witch, 7D);

    assertThat(yanked(witch)).isFalse();
  }

  @Test
  void aTetheredEndermanCannotTeleport() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob enderman = mob("enderman", 2.5D);
    HerbalismMob loose = mob("enderman", -4.5D);
    stacked(player, enderman, 3);

    EntityTeleportEvent held = bench.adapt.post(new EntityTeleportEvent(enderman, enderman.location(), enderman.location().add(20D, 0D, 0D)));
    EntityTeleportEvent free = bench.adapt.post(new EntityTeleportEvent(loose, loose.location(), loose.location().add(20D, 0D, 0D)));

    assertThat(held.isCancelled()).isTrue();
    assertThat(free.isCancelled()).isFalse();
  }

  @Test
  void aRampedPlayerIsSlowedAndOutlinedButNeverTethered() throws ReflectiveOperationException {
    learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().track(rival);
    stacked(player, rival, 3);

    EntityTeleportEvent hop = bench.adapt.post(new EntityTeleportEvent(rival, rival.location(), rival.location().add(5D, 0D, 0D)));

    assertThat(rival.hasEffect(SLOWNESS)).isTrue();
    assertThat(glow.viewersOf(rival)).containsExactly(player.uuid());
    assertThat(hop.isCancelled()).isFalse();
  }

  @Test
  void theSameCreatureIsCaughtAtMostOncePerGap() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob witch = mob("witch", 2.5D);
    stacked(player, witch, 3);
    bench.advance(130);
    glow.clear();

    stacked(player, witch, 3);
    flee(witch, 9D);

    assertThat(glow.viewersOf(witch)).isEmpty();
    assertThat(yanked(witch)).isFalse();
  }

  @Test
  void fliersAndBossesOnlyGlow() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob phantom = mob("phantom", 2.5D);
    HerbalismMob boss = mob("wither", -2.5D, EntityTrait.BOSS);
    stacked(player, phantom, 3);
    stacked(player, boss, 3);

    flee(phantom, 9D);
    flee(boss, -9D);

    assertThat(glow.viewersOf(phantom)).containsExactly(player.uuid());
    assertThat(glow.viewersOf(boss)).containsExactly(player.uuid());
    assertThat(phantom.hasEffect(SLOWNESS)).isFalse();
    assertThat(boss.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void anOwnPetIsNeverCaught() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob wolf = HerbalismMob.pet(bench.platform, player, 2.5D, 0.5D);
    stacked(player, wolf, 3);

    assertThat(glow.viewersOf(wolf)).isEmpty();
  }

  @Test
  void hittingTheTuftEndsTheTether() throws ReflectiveOperationException {
    learn(1);
    HerbalismMob witch = mob("witch", 2.5D);
    stacked(player, witch, 3);
    Loc anchor = witch.location();

    bench.adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_BLOCK, null, null,
        bench.world.blockAt(anchor.blockX(), anchor.blockY() - 1, anchor.blockZ()), null, null, null, null));
    flee(witch, 9D);

    assertThat(yanked(witch)).isFalse();
    assertThat(glow.viewersOf(witch)).isEmpty();
  }

  private static final class RecordingGlow implements ViewerGlowPort {
    private final Map<UUID, Set<UUID>> viewers = new ConcurrentHashMap<>();

    Set<UUID> viewersOf(EntityRef entity) {
      return viewers.getOrDefault(entity.uuid(), Set.of());
    }

    void clear() {
      viewers.clear();
    }

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color) {
      viewers.computeIfAbsent(entity.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(viewer.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer) {
      viewers.remove(entity.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer) {
      viewers.remove(targetId);
      return true;
    }

    @Override
    public void clearLayer(GlowLayer layer) {
      viewers.clear();
    }

    @Override
    public void discardViewer(UUID viewerId) {
    }
  }
}
