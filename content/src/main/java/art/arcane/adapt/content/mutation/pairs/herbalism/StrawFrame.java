package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.GolemFrostFrame;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemSettings;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Golemancy, third ability: a carved pumpkin on two stacked hay bales rises as a straw golem bound to
 * you. Straw golems sit outside Animus Binding's cap, take worker cores only, fight in melee, never melt, burn badly and
 * heal on living ground.
 */
public final class StrawFrame extends PairAbility<StrawFrame.Config> {
  static final DataKey<Integer> STRAW = DataKey.adapt("straw-frame", DataCodecs.INT);
  static final Id HAY = Id.minecraft("hay_block");
  private static final Id HEAD = Id.minecraft("carved_pumpkin");
  private static final Id AIR = Id.minecraft("air");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id STEP = Id.minecraft("block.grass.step");
  private static final Set<DamageCause> BURNS = EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private static final int TOP_LEVEL = 3;
  private final Map<UUID, Loc> lastSeen = new ConcurrentHashMap<>();
  private final List<Id> variants = new ArrayList<>();
  private Subscription exemption = Subscription.NONE;
  private Subscription unbind = Subscription.NONE;

  public StrawFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
    requires(Forgemaster.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    setInterval(Math.max(50L, getConfig().regenMillis));
    for (int level = 1; level <= TOP_LEVEL; level++) {
      Id key = Id.adapt("herbalism/straw_frame_" + level);
      GolemFrostFrame.variant(key, new Straw(level));
      variants.add(key);
    }
    exemption = GolemAnimusBinding.extraCap(this::exempt);
    unbind = GolemancyRuntime.onUnbind((UUID owner, GolemHandle golem) -> lastSeen.remove(golem.entityId()));
  }

  @Override
  public void unregister() {
    exemption.cancel();
    unbind.cancel();
    for (Id key : variants) {
      GolemFrostFrame.removeVariant(key);
    }
    variants.clear();
    lastSeen.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraByLevel, level), 1);
    statLore(v, byLevel(getConfig().healthByLevel, level), 2);
  }

  /** The straw level a golem was built at, or 0 for any other golem. */
  static int strawLevel(@Nullable EntityRef golem) {
    return golem == null ? 0 : Math.max(0, Math.min(TOP_LEVEL, golem.data().getOrDefault(STRAW, 0)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    BlockRef head = e.block();
    if (e.isCancelled() || !e.canBuild() || !HEAD.equals(head.type()) || !HAY.equals(head.relative(0, -1, 0).type())
        || !HAY.equals(head.relative(0, -2, 0).type()) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    fire(e.player(), null, head.center(), false, head);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef head = context(BlockRef.class);
    PlayerRef owner = use.player();
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (head == null || registry == null || !canBlockPlace(owner, head.location())
        || straw(registry, owner.uuid()).size() >= byLevel(getConfig().extraByLevel, use.level())) {
      return Outcome.MISSED;
    }
    BlockRef base = head.relative(0, -2, 0);
    Loc feet = base.center().add(0D, -0.5D, 0D);
    MobRef golem = spawn(feet, use.level());
    if (golem == null) {
      return Outcome.MISSED;
    }
    if (registry.bindBlock(owner, golem, GolemBody.FROST, GolemCoreType.BLANK).isPresent()) {
      golem.remove();
      return Outcome.MISSED;
    }
    head.setType(AIR, false);
    head.relative(0, -1, 0).setType(AIR, false);
    base.setType(AIR, false);
    registry.bind(owner, golem, GolemBody.FROST, GolemCoreType.BLANK);
    HerbalismFidelity.cue(this, golem, "straw_frame", FxArgs.builder().flag("built", true).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(HAY)), 16, 0D, 1.0D, 0D, 0.4D, 0.1D)
            .sound(STEP, 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  private static @Nullable MobRef spawn(Loc at, int level) {
    MobRef[] raised = new MobRef[1];
    EntityRef spawned = at.world().spawn(GolemBody.FROST.entityType(), at, (EntityRef entity) -> {
      entity.data().set(STRAW, level);
      if (entity instanceof MobRef golem) {
        golem.setPlayerCreated(true);
        raised[0] = golem;
      }
    });
    if (raised[0] == null || spawned == null || !spawned.isValid()) {
      if (spawned != null && spawned.isValid()) {
        spawned.remove();
      }
      return null;
    }
    return raised[0];
  }

  /** 1 for each of the owner's straw golems inside their level's extra count, so Animus Binding does not count it. */
  int exempt(PlayerRef owner, GolemHandle golem) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null || strawLevel(golem.entity()) <= 0) {
      return 0;
    }
    int extra = byLevel(getConfig().extraByLevel, Math.max(1, getActiveLevel(owner)));
    int index = straw(registry, owner.uuid()).indexOf(golem);
    return index >= 0 && index < extra ? 1 : 0;
  }

  private static List<GolemHandle> straw(GolemRegistry registry, UUID owner) {
    List<GolemHandle> found = new ArrayList<>();
    for (GolemHandle handle : registry.loadedOf(owner)) {
      if (strawLevel(handle.entity()) > 0) {
        found.add(handle);
      }
    }
    return found;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && BURNS.contains(e.cause()) && strawLevel(e.entity()) > 0) {
      e.setDamage(e.damage() * Math.max(1D, getConfig().fireScale));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (strawLevel(e.entity()) <= 0) {
      return;
    }
    e.drops().removeIf((ItemRef item) -> item == null || SNOWBALL.equals(item.type()));
    e.drops().add(AdaptApi.platform().host().items().create(HAY, getConfig().hayDrops));
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> tend(player));
      }
    }
  }

  /** Heals the owner's straw golems standing on living ground and trails chaff behind the ones walking. */
  void tend(PlayerRef owner) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    int level = getActiveLevel(owner);
    if (registry == null || level <= 0) {
      return;
    }
    for (GolemHandle golem : straw(registry, owner.uuid())) {
      MobRef body = golem.entity();
      if (body != null && body.isValid()) {
        AdaptApi.scheduler().runEntity(body, () -> tend(owner, body, level));
      }
    }
  }

  private void tend(PlayerRef owner, MobRef body, int level) {
    Config config = getConfig();
    if (strawLevel(body) != level) {
      body.data().set(STRAW, level);
    }
    Loc at = body.location();
    BlockRef ground = at.world().blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() - 0.2D), (int) Math.floor(at.z()));
    if (config.livingGround.contains(ground.type().toString()) && !GolemVitals.fullHealth(body)) {
      GolemVitals.heal(body, config.regenAmount, EntityRegainHealthEvent.Reason.REGEN);
    }
    Loc last = lastSeen.put(body.uuid(), at);
    if (last != null && last.sameWorld(at) && last.distanceSquared(at) >= config.trailStep * config.trailStep) {
      HerbalismFidelity.cue(this, body, "straw_frame", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback
              .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(HAY)), 3, 0D, 0.1D, 0D, 0.2D, 0.02D)
              .sound(STEP, 0.4F, 1.0F));
    }
  }

  /** One straw golem build level; Frost Frame applies its health, melee, cores and heat rules. */
  private final class Straw implements GolemFrostFrame.Variant {
    private final int level;

    private Straw(int level) {
      this.level = level;
    }

    @Override
    public boolean matches(MobRef golem) {
      return strawLevel(golem) == level;
    }

    @Override
    public double health(int frostFrameLevel) {
      return byLevel(getConfig().healthByLevel, level);
    }

    @Override
    public double melee(int frostFrameLevel) {
      return byLevel(getConfig().damageByLevel, level);
    }

    @Override
    public boolean heatImmune() {
      return true;
    }

    @Override
    public boolean ranged() {
      return false;
    }

    @Override
    public Set<GolemCoreType> cores() {
      Set<GolemCoreType> cores = EnumSet.of(GolemCoreType.BLANK);
      cores.addAll(GolemSettings.parseCores(getConfig().allowedCores));
      return cores;
    }

    @Override
    public List<ItemRef> drops() {
      return List.of(AdaptApi.platform().host().items().create(HAY, getConfig().hayDrops));
    }
  }

  @ConfigDescription("A carved pumpkin on two hay bales rises as a straw golem bound to you, outside your Animus Binding cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Straw golems you may keep on top of your Animus Binding cap at levels 1, 2 and 3; hardCapPerPlayer still counts them.", impact = "Higher values allow more straw workers.")
    int[] extraByLevel = {2, 3, 4};
    @ConfigDoc(value = "Maximum health of a straw golem built at levels 1, 2 and 3.", impact = "Higher values make straw golems tougher.")
    double[] healthByLevel = {40D, 60D, 80D};
    @ConfigDoc(value = "Melee damage a straw golem adds at levels 1, 2 and 3.", impact = "Higher values make straw golems hit harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Multiplier on fire and lava damage a straw golem takes.", impact = "Higher values make fire deadlier to straw.")
    double fireScale = 3D;
    @ConfigDoc(value = "Cores a straw golem may take besides an empty one; Golemancy's allowed cores for frost bodies still apply.", impact = "Add or remove worker cores.")
    List<String> allowedCores = new ArrayList<>(List.of("harvester", "gatherer", "rancher"));
    @ConfigDoc(value = "Hay bales a straw golem drops when it dies.", impact = "Match the build cost so building and breaking returns it.")
    int hayDrops = 2;
    @ConfigDoc(value = "Milliseconds between straw golem regen and trail checks.", impact = "Lower values heal more often.")
    long regenMillis = 2_000L;
    @ConfigDoc(value = "Health a straw golem regains per check on living ground.", impact = "Higher values heal faster.")
    double regenAmount = 1D;
    @ConfigDoc(value = "Blocks a straw golem heals standing on.", impact = "Add blocks to heal straw golems in more places.")
    List<String> livingGround = new ArrayList<>(List.of("minecraft:grass_block", "minecraft:moss_block", "minecraft:farmland"));
    @ConfigDoc(value = "Blocks a straw golem must walk between checks to leave a chaff trail.", impact = "Lower values trail more often.")
    double trailStep = 1D;
  }
}
