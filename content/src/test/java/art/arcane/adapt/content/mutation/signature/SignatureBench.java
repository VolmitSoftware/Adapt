package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeDisplay;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeViewers;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** One player, the pair's two skills, and the small steps every ability test repeats. */
public final class SignatureBench {
  public static final int Y = 61;

  public final TestPlatform platform;
  public final FakeWorld world;
  public final FakePlayer player;
  public TestAdapt adapt;
  public AdaptPlayer profile;
  public MutationKit kit;
  public SkillRegistry registry;
  private final List<Class<? extends SimpleSkill<?>>> skills;

  public SignatureBench(Path data, List<Class<? extends SimpleSkill<?>>> skills) {
    this(TestPlatform.builder(data).build(), skills);
  }

  /** A bench on {@code platform}, for tests that need fakes the default platform lacks, such as menus. */
  public SignatureBench(TestPlatform platform, List<Class<? extends SimpleSkill<?>>> skills) {
    this.platform = platform;
    this.skills = List.copyOf(skills);
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y, 0.5D);
    start();
  }

  private void start() {
    adapt = TestAdapt.start(platform, skills);
    profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  /** Stops Adapt and starts it again on the same platform, world and player, as a server restart does. */
  public void restart() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
    start();
  }

  public void close() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  /** Whether the player, whose client draws no marks, sees {@code entity} glow. */
  public boolean glows(EntityRef entity) {
    return ((FakeViewers) platform.platform().viewers()).glows(player, entity);
  }

  /** The corners of the glowing block copies the player, whose client draws no marks, sees. */
  public List<Vec3> glowingBlocks() {
    return world.displays().stream().filter((FakeDisplay display) -> display.isValid() && display.isGlowing()
            && display.shownTo(player))
        .map((FakeDisplay display) -> display.location().position()).toList();
  }

  /** Mutates the pair and learns its first ability at {@code level}. */
  public MutationAdaptation signature(String lead, String partner, int level) {
    return ability(lead, partner, AbilitySlot.FIRST, level);
  }

  /** Mutates the pair and learns the ability in {@code slot} at {@code level}. */
  public MutationAdaptation ability(String lead, String partner, AbilitySlot slot, int level) {
    kit.mutate(lead, partner);
    return kit.learn(lead, partner, slot, level);
  }

  /** Sets the parent upgrade of {@code type} to {@code level}, as if learned. */
  public <A extends Adaptation<?>> A upgrade(String skill, Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill(skill)).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine(skill).setAdaptation(upgrade, level);
    return upgrade;
  }

  /** The signature filling the pair's first slot, checked to be a {@code type}. */
  public <S extends Signature<?>> S handler(String lead, String partner, Class<S> type) {
    return handler(lead, partner, AbilitySlot.FIRST, type);
  }

  /** The signature filling {@code slot} of the pair, checked to be a {@code type}. */
  public <S extends Signature<?>> S handler(String lead, String partner, AbilitySlot slot, Class<S> type) {
    MutationAdaptation adaptation = kit.adaptation(lead, partner, slot);
    assertThat(adaptation.getSignature()).isInstanceOf(type);
    return type.cast(adaptation.getSignature());
  }

  /** Whether the engine would run {@code signature} for the bench player now: false while its cooldown runs. */
  public boolean ready(Signature<?> signature) {
    return registry.getMutationEngine().ready(signature, player);
  }

  public BlockBreakEvent breakBlock(BlockRef block) {
    return adapt.post(new BlockBreakEvent(player, block, true, 0));
  }

  public void advance(int ticks) {
    platform.scheduler().advance(ticks);
  }

  /** Run the effect frames directly. The normal director ticks on elapsed time, even with a manual scheduler. */
  public void renderMutationGesture() {
    for (int tick = 0; tick <= 6; tick++) {
      adapt.core().getFxDirector().onTick();
    }
  }

  /** Items of {@code type} in the inventory, the off hand and on the ground. */
  public int count(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    for (FakeItemEntity item : world.items()) {
      if (item.isValid() && item.item().type().equals(type)) {
        count += item.item().amount();
      }
    }
    return count;
  }

  public int placed(Id type, List<BlockRef> blocks) {
    int placed = 0;
    for (BlockRef block : blocks) {
      placed += block.type().equals(type) ? 1 : 0;
    }
    return placed;
  }
}
