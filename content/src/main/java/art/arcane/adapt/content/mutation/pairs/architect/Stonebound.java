package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Golemancy, first ability: four building blocks of one type in an iron golem's T, capped with a
 * carved pumpkin, raise a golem bound to you with no core. Its health, armor and attack follow the block's heft, it
 * takes less damage, a block of its body heals it, and when it dies it drops its four body blocks and nothing else.
 */
public final class Stonebound extends PairAbility<Stonebound.Config> {
  private static final Set<String> HEADS = Set.of("carved_pumpkin", "jack_o_lantern");
  private static final Id HEALTH_KEY = Id.adapt("mut/architect-golemancy/stonebound/health");
  private static final Id ARMOR_KEY = Id.adapt("mut/architect-golemancy/stonebound/armor");
  private static final Id ATTACK_KEY = Id.adapt("mut/architect-golemancy/stonebound/attack");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final BlockFace[][] ARMS = {{BlockFace.EAST, BlockFace.WEST}, {BlockFace.NORTH, BlockFace.SOUTH}};
  private final PlacedBlocks heads = new PlacedBlocks(16);
  private final MutationStore.PlayerSlot<List<String>> bodies = MutationStore.player(this, "bodies", DataCodecs.STRING_LIST, 16_384);

  public Stonebound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageReductionByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().healByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** A golem's health, armor and attack as its body block makes them. */
  public record Stats(double health, double armor, double attack) {
  }

  /** The stats a body of {@code block} gives, from the block's heft. */
  public Stats stats(Id block) {
    Config c = getConfig();
    double heft = ArchitectBrickbat.heft(block);
    double health = Math.min(c.healthCap, c.healthBase + c.healthPerHeft * heft);
    double armor = Math.min(c.armorCap, Math.max(0D, (heft - c.armorFreeHeft) * c.armorPerHeft));
    return new Stats(health, armor, c.attackBase + c.attackPerHeft * heft);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    BlockRef head = e.block();
    if (!HEADS.contains(head.type().path()) || getActiveLevel(player) <= 0) {
      return;
    }
    heads.record(player, head);
    Frame frame = frame(player, head);
    if (frame == null || !readyToFire(player)) {
      return;
    }
    build(player, frame);
  }

  /** A vanilla iron golem you just capped wakes bound too, with the stats of iron. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    if (heads.isEmpty() || e.reason() != CreatureSpawnEvent.Reason.BUILD_IRONGOLEM || !(e.entity() instanceof MobRef golem)) {
      return;
    }
    PlayerRef builder = builder(e.location());
    if (builder != null && getActiveLevel(builder) > 0) {
      AdaptApi.scheduler().runAt(e.location(), () -> fire(builder, golem, golem.location(), false, new Frame(IRON_BLOCK, List.of(), null)), 1L);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof LivingRef golem) || !GolemBody.IRON.entityType().equals(golem.type())) {
      return;
    }
    Built built = built(golem);
    if (built != null && built.owner() != null) {
      int level = getActiveLevel(built.owner());
      if (level > 0) {
        e.setDamage(e.damage() * (1D - byLevel(getConfig().damageReductionByLevel, level)));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !(e.clicked() instanceof LivingRef golem) || getActiveLevel(player) <= 0) {
      return;
    }
    Built built = built(golem);
    if (built == null || !built.handle().owner().equals(player.uuid())) {
      return;
    }
    ItemRef hand = player.inventory().hand(e.hand());
    if (hand == null || hand.isEmpty() || !built.block().equals(hand.type()) || golem.health() >= golem.maxHealth()) {
      return;
    }
    golem.setHealth(Math.min(golem.maxHealth(), golem.health() + golem.maxHealth() * byLevel(getConfig().healByLevel, getActiveLevel(player))));
    hand.setAmount(hand.amount() - 1);
    player.inventory().setHand(e.hand(), hand);
    cue(golem.location().add(0D, 1D, 0D), built.block(), true, player);
  }

  /** The golem drops its four body blocks and nothing else. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (!GolemBody.IRON.entityType().equals(e.entity().type())) {
      return;
    }
    Built built = built(e.entity());
    if (built == null) {
      return;
    }
    e.drops().clear();
    e.setDroppedExp(0);
    ItemOps items = AdaptApi.platform().host().items();
    for (int part = 0; part < getConfig().bodyBlocks; part++) {
      e.drops().add(items.create(built.block()));
    }
    PlayerRef owner = built.owner();
    if (owner != null) {
      forget(owner, built.handle().id());
    }
  }

  @Override
  public void onTick() {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef owner = data.player();
      List<String> entries = owner == null || getActiveLevel(owner) <= 0 ? null : bodies.get(owner);
      if (entries == null) {
        continue;
      }
      for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
        Id block = blockOf(entries, handle.id());
        MobRef body = handle.entity();
        if (block != null && body != null && body.isValid()) {
          AdaptApi.scheduler().runEntity(body, () -> apply(body, block));
        }
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Frame frame = context(Frame.class);
    PlayerRef owner = use.player();
    if (frame == null || !(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Optional<GolemBody> body = GolemBody.of(golem);
    if (registry.isEmpty() || body.isEmpty()) {
      return Outcome.MISSED;
    }
    Optional<GolemRegistry.BindBlock> refused = registry.get().bindBlock(owner, golem, body.get(), GolemCoreType.BLANK);
    if (refused.isPresent()) {
      Text reason = refusal(refused.get(), body.get());
      if (reason != null) {
        HudStatus.show(owner, reason.resolve(owner));
      }
      return Outcome.MISSED;
    }
    for (BlockRef part : frame.blocks()) {
      part.setType(Id.minecraft("air"), true);
    }
    if (frame.head() != null) {
      frame.head().setType(Id.minecraft("air"), true);
    }
    GolemHandle handle = registry.get().bind(owner, golem, body.get(), GolemCoreType.BLANK);
    remember(owner, handle.id(), frame.type());
    apply(golem, frame.type());
    golem.setHealth(golem.maxHealth());
    HudStatus.cooldown(owner, this, cooldownMillis(use.level()));
    cue(golem.location().add(0D, 1D, 0D), frame.type(), false, owner);
    return Outcome.QUIET;
  }

  private void build(PlayerRef player, Frame frame) {
    Loc base = frame.blocks().get(frame.blocks().size() - 1).center();
    EntityRef spawned = player.world().spawn(GolemBody.IRON.entityType(), base.add(0D, -0.5D, 0D), (EntityRef entity) -> {
    });
    if (!(spawned instanceof MobRef golem)) {
      return;
    }
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Optional<GolemRegistry.BindBlock> refused = registry.isEmpty() ? Optional.empty()
        : registry.get().bindBlock(player, golem, GolemBody.IRON, GolemCoreType.BLANK);
    if (refused.isPresent()) {
      golem.remove();
      Text reason = refusal(refused.get(), GolemBody.IRON);
      if (reason != null) {
        HudStatus.show(player, reason.resolve(player));
      }
      return;
    }
    if (!fire(player, golem, golem.location(), false, frame)) {
      golem.remove();
    }
  }

  /** The T under {@code head}: four blocks of one type, all placed by {@code player} lately, that the player may break. */
  private @Nullable Frame frame(PlayerRef player, BlockRef head) {
    BlockRef shoulder = head.relative(BlockFace.DOWN);
    BlockRef body = shoulder.relative(BlockFace.DOWN);
    Id type = shoulder.type();
    if (!solid(shoulder)) {
      return null;
    }
    long now = System.currentTimeMillis();
    for (BlockFace[] arms : ARMS) {
      List<BlockRef> parts = List.of(shoulder.relative(arms[0]), shoulder.relative(arms[1]), shoulder, body);
      boolean joined = true;
      for (BlockRef part : parts) {
        joined &= part.type().equals(type) && builtBy(part, player, now) && canBlockBreak(player, part.location());
      }
      if (joined && canBlockBreak(player, head.location())) {
        return new Frame(type, new ArrayList<>(parts), head);
      }
    }
    return null;
  }

  private boolean builtBy(BlockRef block, PlayerRef player, long now) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    return mark != null && mark.owner().equals(player.uuid()) && mark.type().equals(block.type())
        && now - mark.placedAtMillis() <= getConfig().buildWindowMillis;
  }

  private boolean solid(BlockRef block) {
    return !block.isAir() && !block.isLiquid() && block.isSolid()
        && AdaptApi.platform().host().items().blockHardness(block.type()) > 0F
        && AdaptApi.platform().host().items().isBlock(block.type());
  }

  private @Nullable PlayerRef builder(Loc at) {
    for (int dy = -1; dy <= 3; dy++) {
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          BlockRef block = at.world().blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          PlacedBlocks.Placement placement = heads.recorded(block);
          if (placement != null && placement.placedWithin(System.currentTimeMillis(), getConfig().buildWindowMillis)) {
            heads.forget(block);
            return AdaptApi.platform().host().player(placement.owner());
          }
        }
      }
    }
    return null;
  }

  private void apply(LivingRef golem, Id block) {
    Stats stats = stats(block);
    golem.setTransientModifier(Attributes.MAX_HEALTH,
        new AttributeMod(HEALTH_KEY, stats.health() - getConfig().referenceHealth, AttributeOperation.ADD_VALUE));
    golem.setTransientModifier(Attributes.ARMOR, new AttributeMod(ARMOR_KEY, stats.armor(), AttributeOperation.ADD_VALUE));
    golem.setTransientModifier(Attributes.ATTACK_DAMAGE,
        new AttributeMod(ATTACK_KEY, stats.attack() - getConfig().referenceAttack, AttributeOperation.ADD_VALUE));
  }

  private @Nullable Built built(EntityRef entity) {
    Optional<GolemHandle> handle = GolemancyRuntime.handle(entity);
    if (handle.isEmpty()) {
      return null;
    }
    PlayerRef owner = AdaptApi.platform().host().player(handle.get().owner());
    List<String> entries = owner == null ? null : bodies.get(owner);
    Id block = entries == null ? null : blockOf(entries, handle.get().id());
    return block == null ? null : new Built(handle.get(), owner, block);
  }

  private static @Nullable Id blockOf(List<String> entries, UUID golem) {
    String prefix = golem + "=";
    for (String entry : entries) {
      if (entry.startsWith(prefix)) {
        return Id.parse(entry.substring(prefix.length()));
      }
    }
    return null;
  }

  private void remember(PlayerRef owner, UUID golem, Id block) {
    List<String> entries = new ArrayList<>(bodies.getOr(owner, ArrayList::new));
    entries.removeIf((String entry) -> entry.startsWith(golem + "="));
    entries.add(golem + "=" + block);
    bodies.set(owner, entries);
  }

  private void forget(PlayerRef owner, UUID golem) {
    List<String> stored = bodies.get(owner);
    List<String> entries = stored == null ? new ArrayList<>() : new ArrayList<>(stored);
    if (entries.removeIf((String entry) -> entry.startsWith(golem + "="))) {
      bodies.set(owner, entries);
    }
  }

  private void cue(Loc at, Id block, boolean heal, PlayerRef player) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    cue(at, new FxCue(ArchitectDeclarations.Cues.STONEBOUND, FxArgs.builder().id("block", block).flag("heal", heal).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> {
          if (state != null) {
            plain.burst(Particles.blockCrack(state), heal ? 8 : 18, 0.6D);
          }
          plain.sound(heal ? Sounds.ENTITY_IRON_GOLEM_REPAIR : Sounds.BLOCK_STONE_PLACE, 0.8F, heal ? 1.1F : 0.8F);
        });
  }

  /** Why the built golem did not wake bound, or null when there is nothing to tell. */
  private static @Nullable Text refusal(GolemRegistry.BindBlock block, GolemBody body) {
    return switch (block) {
      case PLAYER_CAP -> Text.key("adapt.golemancy.binding.golem_cap")
          .withMarkup("count", String.valueOf(GolemancyRuntime.settings().hardCapPerPlayer()));
      case CHUNK_CAP -> Text.key("adapt.golemancy.binding.chunk_cap")
          .withMarkup("count", String.valueOf(GolemancyRuntime.settings().maxBoundGolemsPerChunk()));
      case SERVER_CAP -> Text.key("adapt.golemancy.stasis.server_cap");
      case OWNER_DATA_UNAVAILABLE -> Text.key("adapt.golemancy.binding.unavailable");
      case CORE_NOT_ALLOWED -> GolemFit.coreRefusal(body, GolemCoreType.BLANK);
      case ALREADY_BOUND, BODY_MISMATCH -> null;
    };
  }

  private record Frame(Id type, List<BlockRef> blocks, @Nullable BlockRef head) {
  }

  private record Built(GolemHandle handle, @Nullable PlayerRef owner, Id block) {
  }

  @ConfigDescription("Four building blocks of one type in an iron golem's T, under a carved pumpkin, raise a bound golem as tough as the block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of damage a golem built this way ignores at levels 1, 2 and 3.", impact = "Higher values make built golems tougher.")
    double[] damageReductionByLevel = {0.1D, 0.15D, 0.25D};
    @ConfigDoc(value = "Share of its health one body block heals at levels 1, 2 and 3.", impact = "Higher values heal faster.")
    double[] healByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "How soon after you place the four blocks the pumpkin must go on, in milliseconds.", impact = "Higher values allow slower builds.")
    long buildWindowMillis = 10_000L;
    @ConfigDoc(value = "Health of a golem built from a block with no heft.", impact = "Higher values raise every built golem's health.")
    double healthBase = 88D;
    @ConfigDoc(value = "Health added per point of block heft.", impact = "Higher values favor heavy blocks.")
    double healthPerHeft = 5.1D;
    @ConfigDoc(value = "Most health a built golem has.", impact = "Lower values flatten the gap between blocks.")
    double healthCap = 140D;
    @ConfigDoc(value = "Heft a block must pass before it gives armor.", impact = "Higher values leave light blocks unarmored.")
    double armorFreeHeft = 2D;
    @ConfigDoc(value = "Armor added per point of heft above the free heft.", impact = "Higher values armor heavy blocks faster.")
    double armorPerHeft = 1.5D;
    @ConfigDoc(value = "Most armor a built golem has.", impact = "Lower values cap the toughest golems.")
    double armorCap = 12D;
    @ConfigDoc(value = "Attack damage of a golem built from a block with no heft.", impact = "Higher values raise every built golem's attack.")
    double attackBase = 12D;
    @ConfigDoc(value = "Attack damage added per point of block heft.", impact = "Higher values favor heavy blocks.")
    double attackPerHeft = 0.6D;
    @ConfigDoc(value = "Base health of a golem before this ability changes it.", impact = "Set it to the golem's health so the change adds up to the figure above.")
    double referenceHealth = 100D;
    @ConfigDoc(value = "Base attack of a golem before this ability changes it.", impact = "Set it to the golem's attack so the change adds up to the figure above.")
    double referenceAttack = 15D;
    @ConfigDoc(value = "Body blocks a dead golem drops.", impact = "Higher values return more blocks than the build used.")
    int bodyBlocks = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 5_000L, 5_000L};
    }
  }
}
